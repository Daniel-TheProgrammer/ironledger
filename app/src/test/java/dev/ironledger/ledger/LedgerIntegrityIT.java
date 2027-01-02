package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ironledger.testing.PostgresBacked;
import dev.ironledger.testing.TestDatabase;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The invariant checker and the balance rebuild. Broken states are planted as the superuser,
 * because neither the application's code nor its database role can create them.
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class LedgerIntegrityIT extends PostgresBacked {

  private static final String[] CURRENCIES = {"EUR", "USD", "JPY", "KWD"};

  @Autowired LedgerService ledger;
  @Autowired LedgerIntegrity integrity;

  private final JdbcClient superuser = TestDatabase.asSuperuser();

  @BeforeEach
  void emptyLedger() {
    TestDatabase.emptyLedger();
  }

  @Test
  void anEmptyLedgerIsSound() {
    assertThat(integrity.check()).isEmpty();
    assertThat(integrity.rebuildBalances()).isZero();
  }

  @Test
  void rebuiltBalancesMatchStoredBalancesOnGeneratedData() {
    Map<AccountId, Long> expected = postGeneratedEntries(new Random(20270102), 600);

    assertThat(integrity.check()).isEmpty();
    assertThat(integrity.rebuildBalances()).as("balances the rebuild had to correct").isZero();
    expected.forEach((account, balance) ->
        assertThat(ledger.balanceOf(account).minor())
            .as("balance of %s", account)
            .isEqualTo(balance));
  }

  @Test
  void aRebuildRestoresEveryBalanceFromPostingsAlone() {
    Map<AccountId, Long> expected = postGeneratedEntries(new Random(7), 200);
    superuser.sql("UPDATE account_balance SET balance_minor = 123456789").update();

    int corrected = integrity.rebuildBalances();

    assertThat(corrected).isGreaterThan(0).isLessThanOrEqualTo(expected.size());
    assertThat(integrity.check()).isEmpty();
    expected.forEach((account, balance) ->
        assertThat(ledger.balanceOf(account).minor())
            .as("balance of %s", account)
            .isEqualTo(balance));
  }

  @Test
  void reportsAStoredBalanceThatDisagreesWithItsPostings() {
    AccountId settlement = system("EUR");
    AccountId wallet = wallet("EUR");
    topUp(settlement, wallet, 5000);
    superuser
        .sql("UPDATE account_balance SET balance_minor = 5001 WHERE account_id = ?")
        .param(wallet.value())
        .update();

    assertThat(integrity.check())
        .containsExactly(
            new InvariantViolation(
                Invariant.BALANCES_MATCH_POSTINGS,
                wallet.toString(),
                "stored 5001, postings give 5000"));

    assertThat(integrity.rebuildBalances()).isEqualTo(1);
    assertThat(integrity.check()).isEmpty();
    assertThat(ledger.balanceOf(wallet).minor()).isEqualTo(5000);
  }

  @Test
  void reportsAnAccountWhoseStoredBalanceIsMissing() {
    AccountId wallet = wallet("EUR");
    superuser
        .sql("DELETE FROM account_balance WHERE account_id = ?")
        .param(wallet.value())
        .update();

    assertThat(integrity.check())
        .containsExactly(
            new InvariantViolation(
                Invariant.BALANCES_MATCH_POSTINGS,
                wallet.toString(),
                "stored nothing, postings give 0"));
    assertThat(integrity.rebuildBalances()).isZero();
    assertThat(integrity.check()).hasSize(1);
  }

  @Test
  void reportsAnUnbalancedEntryPlantedBehindTheTrigger() {
    AccountId settlement = system("EUR");
    AccountId wallet = wallet("EUR");
    topUp(settlement, wallet, 5000);
    UUID planted = UUID.randomUUID();
    plantWithTriggersOff(
        """
        INSERT INTO journal_entry (id, type, reference) VALUES ('%1$s', 'FORGED', 'free-money');
        INSERT INTO posting (journal_entry_id, account_id, currency, direction, amount_minor)
        VALUES ('%1$s', '%2$s', 'EUR', 'CREDIT', 900), ('%1$s', '%3$s', 'EUR', 'DEBIT', 100);
        """
            .formatted(planted, wallet, settlement));

    List<InvariantViolation> violations = integrity.check();

    assertThat(violations)
        .contains(
            new InvariantViolation(
                Invariant.ENTRIES_BALANCE, planted.toString(), "type FORGED, reference free-money"),
            new InvariantViolation(
                Invariant.LEDGER_BALANCES, "EUR", "debits exceed credits by -800 minor units"),
            new InvariantViolation(
                Invariant.BALANCES_MATCH_POSTINGS,
                wallet.toString(),
                "stored 5000, postings give 5900"));
    assertThat(violations).hasSize(4);
  }

  @Test
  void reportsAnEntryWithoutPostings() {
    UUID planted = UUID.randomUUID();
    plantWithTriggersOff(
        "INSERT INTO journal_entry (id, type, reference) VALUES ('%s', 'HOLLOW', 'nothing');"
            .formatted(planted));

    assertThat(integrity.check())
        .containsExactly(
            new InvariantViolation(
                Invariant.ENTRIES_BALANCE, planted.toString(), "type HOLLOW, reference nothing"));
  }

  @Test
  void reportsAnAccountBelowItsFloor() {
    AccountId settlement = system("EUR");
    AccountId wallet = wallet("EUR");
    topUp(settlement, wallet, 5000);
    String floor = "CHECK (min_minor IS NULL OR balance_minor >= min_minor)";
    superuser.sql("ALTER TABLE account_balance DROP CONSTRAINT account_balance_check").update();
    try {
      superuser
          .sql("UPDATE account_balance SET min_minor = 6000 WHERE account_id = ?")
          .param(wallet.value())
          .update();

      assertThat(integrity.check())
          .containsExactly(
              new InvariantViolation(
                  Invariant.BALANCES_RESPECT_FLOORS,
                  wallet.toString(),
                  "balance 5000 is below floor 6000"));
    } finally {
      superuser.sql("UPDATE account_balance SET min_minor = 0").update();
      superuser
          .sql("ALTER TABLE account_balance ADD CONSTRAINT account_balance_check " + floor)
          .update();
    }
  }

  @Test
  void aRebuildDuringPostingNeverLeavesAWrongBalance() throws Exception {
    AccountId settlement = system("EUR");
    List<AccountId> wallets = List.of(wallet("EUR"), wallet("EUR"), wallet("EUR"));
    wallets.forEach(wallet -> topUp(settlement, wallet, 1_000_000));
    AtomicBoolean posting = new AtomicBoolean(true);
    int workers = 4;
    int entriesPerWorker = 80;

    try (ExecutorService executor = Executors.newFixedThreadPool(workers + 1)) {
      Future<Integer> rebuilds =
          executor.submit(() -> {
            int corrected = 0;
            while (posting.get()) {
              corrected += integrity.rebuildBalances();
              assertThat(integrity.check()).isEmpty();
            }
            return corrected;
          });
      List<Future<?>> posters = new ArrayList<>();
      for (int worker = 0; worker < workers; worker++) {
        int id = worker;
        posters.add(
            executor.submit(() -> {
              Random random = new Random(id);
              for (int i = 0; i < entriesPerWorker; i++) {
                int from = random.nextInt(wallets.size());
                int to = (from + 1) % wallets.size();
                transfer(wallets.get(from), wallets.get(to), 1 + random.nextInt(100));
              }
            }));
      }
      for (Future<?> poster : posters) {
        poster.get();
      }
      posting.set(false);

      assertThat(rebuilds.get()).as("balances a rebuild had to correct").isZero();
    }

    assertThat(integrity.check()).isEmpty();
    assertThat(wallets.stream().mapToLong(wallet -> ledger.balanceOf(wallet).minor()).sum())
        .isEqualTo(3_000_000);
  }

  /**
   * Posts random entries across accounts of every kind and currency, and returns the balance each
   * account should end with. That expectation is worked out here in Java, independently of the SQL
   * that the ledger and the checker use.
   */
  private Map<AccountId, Long> postGeneratedEntries(Random random, int attempts) {
    Map<String, List<Account>> byCurrency = new HashMap<>();
    Map<AccountId, Long> expected = new HashMap<>();
    for (String code : CURRENCIES) {
      Currency currency = Currency.getInstance(code);
      List<Account> accounts = new ArrayList<>();
      for (AccountKind kind : AccountKind.values()) {
        accounts.add(ledger.open(NewAccount.system(kind, currency)));
      }
      for (int i = 0; i < 3; i++) {
        accounts.add(
            ledger.open(NewAccount.ownedBy(UUID.randomUUID(), AccountKind.LIABILITY, currency)));
      }
      accounts.forEach(account -> expected.put(account.id(), 0L));
      byCurrency.put(code, accounts);
    }

    List<JournalEntry> posted = new ArrayList<>();
    for (int i = 0; i < attempts; i++) {
      try {
        JournalEntry entry;
        if (!posted.isEmpty() && random.nextInt(10) == 0) {
          entry = ledger.reverse(posted.remove(random.nextInt(posted.size())).id());
        } else {
          entry = ledger.post(generatedEntry(random, byCurrency, "generated-" + i));
          posted.add(entry);
        }
        for (Posting posting : entry.postings()) {
          AccountKind kind = ledger.findAccount(posting.account()).orElseThrow().kind();
          long signed =
              posting.direction() == kind.normalSide()
                  ? posting.amount().minor()
                  : -posting.amount().minor();
          expected.merge(posting.account(), signed, Long::sum);
        }
      } catch (InsufficientFundsException refused) {
        // Expected now and then: wallets have a floor of zero. A refusal changes nothing.
      }
    }
    assertThat(posted).as("entries that were actually posted").hasSizeGreaterThan(attempts / 4);
    return expected;
  }

  /** One or two currencies, and in each a debit side and a credit side of one or two postings. */
  private static NewJournalEntry generatedEntry(
      Random random, Map<String, List<Account>> byCurrency, String reference) {
    List<Posting> postings = new ArrayList<>();
    int currencies = 1 + random.nextInt(2);
    for (int c = 0; c < currencies; c++) {
      String code = CURRENCIES[(random.nextInt(CURRENCIES.length) + c) % CURRENCIES.length];
      List<Account> accounts = byCurrency.get(code);
      long total = 2 + random.nextInt(20_000);
      long part = 1 + random.nextLong(total - 1);
      for (long amount :
          random.nextBoolean() ? new long[] {total} : new long[] {part, total - part}) {
        postings.add(Posting.debit(pick(random, accounts), Money.of(amount, code)));
      }
      for (long amount :
          random.nextBoolean() ? new long[] {total} : new long[] {part, total - part}) {
        postings.add(Posting.credit(pick(random, accounts), Money.of(amount, code)));
      }
    }
    return new NewJournalEntry("GENERATED", reference, postings);
  }

  private static AccountId pick(Random random, List<Account> accounts) {
    return accounts.get(random.nextInt(accounts.size())).id();
  }

  /** Runs statements with triggers disabled, the way only a superuser can. */
  private void plantWithTriggersOff(String statements) {
    superuser
        .sql("BEGIN; SET LOCAL session_replication_role = replica; " + statements + " COMMIT;")
        .update();
  }

  private AccountId system(String currency) {
    return ledger.open(NewAccount.system(AccountKind.ASSET, Currency.getInstance(currency))).id();
  }

  private AccountId wallet(String currency) {
    return ledger
        .open(
            NewAccount.ownedBy(
                UUID.randomUUID(), AccountKind.LIABILITY, Currency.getInstance(currency)))
        .id();
  }

  private void topUp(AccountId settlement, AccountId wallet, long minor) {
    ledger.post(
        new NewJournalEntry(
            "TOP_UP",
            UUID.randomUUID().toString(),
            List.of(
                Posting.debit(settlement, Money.of(minor, "EUR")),
                Posting.credit(wallet, Money.of(minor, "EUR")))));
  }

  private void transfer(AccountId from, AccountId to, long minor) {
    ledger.post(
        new NewJournalEntry(
            "TRANSFER",
            UUID.randomUUID().toString(),
            List.of(
                Posting.debit(from, Money.of(minor, "EUR")),
                Posting.credit(to, Money.of(minor, "EUR")))));
  }
}
