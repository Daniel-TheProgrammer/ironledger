package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ironledger.testing.PostgresBacked;
import dev.ironledger.testing.TestDatabase;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class LedgerServiceIT extends PostgresBacked {

  private static final Currency EUR = Currency.getInstance("EUR");

  @Autowired LedgerService ledger;
  @Autowired LedgerIntegrity integrity;
  @Autowired JdbcClient jdbc;
  @Autowired TransactionTemplate transaction;

  private AccountId settlement;
  private AccountId feeRevenue;
  private AccountId merchant;
  private AccountId ana;
  private AccountId ben;

  @BeforeEach
  void openAccounts() {
    TestDatabase.emptyLedger();
    settlement = ledger.open(NewAccount.system(AccountKind.ASSET, EUR)).id();
    feeRevenue = ledger.open(NewAccount.system(AccountKind.REVENUE, EUR)).id();
    merchant = ledger.open(NewAccount.ownedBy(UUID.randomUUID(), AccountKind.LIABILITY, EUR)).id();
    ana = ledger.open(NewAccount.ownedBy(UUID.randomUUID(), AccountKind.LIABILITY, EUR)).id();
    ben = ledger.open(NewAccount.ownedBy(UUID.randomUUID(), AccountKind.LIABILITY, EUR)).id();
  }

  @Test
  void opensAnAccountWithNothingInIt() {
    UUID owner = UUID.randomUUID();

    Account opened = ledger.open(NewAccount.ownedBy(owner, AccountKind.LIABILITY, EUR));

    assertThat(opened.owner()).contains(owner);
    assertThat(opened.kind()).isEqualTo(AccountKind.LIABILITY);
    assertThat(opened.currency()).isEqualTo(EUR);
    assertThat(opened.status()).isEqualTo(AccountStatus.ACTIVE);
    assertThat(ledger.findAccount(opened.id())).contains(opened);
    assertThat(ledger.balanceOf(opened.id())).isEqualTo(Money.zero(EUR));
    assertThat(ledger.findAccount(settlement).orElseThrow().owner()).isEmpty();
  }

  @Test
  void aTopUpCreditsTheWalletAndDebitsSettlement() {
    topUp(ana, 5000);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(5000));
    assertThat(ledger.balanceOf(settlement)).isEqualTo(eur(5000));
  }

  @Test
  void aTransferMovesMoneyBetweenWallets() {
    topUp(ana, 5000);

    transfer("dinner", ana, ben, 2000);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(3000));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(2000));
  }

  @Test
  void aCaptureSplitsTheAmountBetweenTheMerchantAndTheFee() {
    capture("order-1", 10000, 250);

    assertThat(ledger.balanceOf(settlement)).isEqualTo(eur(10000));
    assertThat(ledger.balanceOf(merchant)).isEqualTo(eur(9750));
    assertThat(ledger.balanceOf(feeRevenue)).isEqualTo(eur(250));
  }

  @Test
  void aFullRefundKeepsTheFee() {
    capture("order-1", 10000, 250);
    capture("order-2", 10000, 250);

    ledger.post(
        new NewJournalEntry(
            "REFUND",
            "order-1",
            List.of(Posting.debit(merchant, eur(10000)), Posting.credit(settlement, eur(10000)))));

    assertThat(ledger.balanceOf(merchant)).isEqualTo(eur(9500));
    assertThat(ledger.balanceOf(settlement)).isEqualTo(eur(10000));
    assertThat(ledger.balanceOf(feeRevenue)).isEqualTo(eur(500));
  }

  @Test
  void aPostedEntryCanBeReadBack() {
    JournalEntry posted = topUp(ana, 5000);

    JournalEntry found = ledger.findEntry(posted.id()).orElseThrow();

    assertThat(found).isEqualTo(posted);
    assertThat(found.type()).isEqualTo("TOP_UP");
    assertThat(found.reverses()).isEmpty();
    assertThat(found.postings())
        .containsExactly(Posting.debit(settlement, eur(5000)), Posting.credit(ana, eur(5000)));
  }

  @Test
  void severalPostingsToOneAccountAreNetted() {
    topUp(ana, 100);

    // Ana could not afford the 150 debit alone. Within the entry she also receives 100.
    ledger.post(
        new NewJournalEntry(
            "NETTED",
            "ref",
            List.of(
                Posting.debit(ana, eur(150)),
                Posting.credit(ana, eur(100)),
                Posting.credit(ben, eur(50)))));

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(50));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(50));
  }

  @Test
  void aWalletCanBeEmptiedButNotOverdrawn() {
    topUp(ana, 2000);
    transfer("all-of-it", ana, ben, 2000);

    assertThatThrownBy(() -> transfer("one-more-cent", ana, ben, 1))
        .isInstanceOf(InsufficientFundsException.class);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(0));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(2000));
    assertThat(entries()).isEqualTo(2);
  }

  @Test
  void aSystemAccountHasNoFloor() {
    ledger.post(
        new NewJournalEntry(
            "PAYOUT",
            "ref",
            List.of(Posting.credit(settlement, eur(700)), Posting.debit(feeRevenue, eur(700)))));

    assertThat(ledger.balanceOf(settlement)).isEqualTo(eur(-700));
  }

  @Test
  void refusesAPostingToAnAccountThatDoesNotExist() {
    AccountId nobody = new AccountId(UUID.randomUUID());
    topUp(ana, 100);

    assertThatThrownBy(() -> transfer("to-nobody", ana, nobody, 100))
        .isInstanceOf(AccountNotFoundException.class)
        .hasMessageContaining(nobody.toString());

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(100));
    assertThatThrownBy(() -> ledger.balanceOf(nobody)).isInstanceOf(AccountNotFoundException.class);
    assertThat(ledger.findAccount(nobody)).isEmpty();
  }

  @Test
  void refusesAPostingInAnotherCurrencyThanItsAccount() {
    topUp(ana, 100);

    assertThatThrownBy(() ->
            ledger.post(
                new NewJournalEntry(
                    "TRANSFER",
                    "dollars",
                    List.of(
                        Posting.debit(ana, Money.of(100, "USD")),
                        Posting.credit(ben, Money.of(100, "USD"))))))
        .isInstanceOf(CurrencyMismatchException.class);

    assertThat(entries()).isEqualTo(1);
  }

  @Test
  void refusesToPostTheSameBusinessEventTwice() {
    topUp(ana, 5000);
    transfer("dinner", ana, ben, 2000);

    assertThatThrownBy(() -> transfer("dinner", ana, ben, 2000))
        .isInstanceOf(DuplicateJournalEntryException.class)
        .hasMessageContaining("dinner");

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(3000));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(2000));
  }

  @Test
  void aBalanceThatWouldOverflowIsRefusedAndNothingIsStored() {
    topUp(ana, Long.MAX_VALUE);

    assertThatThrownBy(() -> topUp(ana, 1)).isInstanceOf(ArithmeticException.class);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(Long.MAX_VALUE));
    assertThat(entries()).isEqualTo(1);
  }

  @Test
  void reversingAnEntryPostsItsMirrorImageAndKeepsTheOriginal() {
    topUp(ana, 5000);
    JournalEntry original = transfer("dinner", ana, ben, 2000);

    JournalEntry reversal = ledger.reverse(original.id());

    assertThat(reversal.type()).isEqualTo(LedgerService.REVERSAL);
    assertThat(reversal.reference()).isEqualTo(original.id().toString());
    assertThat(reversal.reverses()).contains(original.id());
    assertThat(reversal.postings())
        .containsExactly(Posting.credit(ana, eur(2000)), Posting.debit(ben, eur(2000)));
    assertThat(ledger.findEntry(reversal.id())).contains(reversal);
    assertThat(ledger.findEntry(original.id())).contains(original);
    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(5000));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(0));
  }

  @Test
  void anEntryCanBeReversedOnlyOnce() {
    topUp(ana, 5000);
    JournalEntry original = transfer("dinner", ana, ben, 2000);
    ledger.reverse(original.id());

    assertThatThrownBy(() -> ledger.reverse(original.id()))
        .isInstanceOf(EntryAlreadyReversedException.class);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(5000));
    assertThat(entries()).isEqualTo(3);
  }

  @Test
  void refusesToReverseAnEntryThatDoesNotExist() {
    assertThatThrownBy(() -> ledger.reverse(new JournalEntryId(UUID.randomUUID())))
        .isInstanceOf(JournalEntryNotFoundException.class);
  }

  @Test
  void refusesAReversalWhenTheMoneyHasAlreadyMovedOn() {
    JournalEntry topUp = topUp(ana, 5000);
    transfer("spent", ana, ben, 5000);

    assertThatThrownBy(() -> ledger.reverse(topUp.id()))
        .isInstanceOf(InsufficientFundsException.class);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(0));
  }

  @Test
  void aRefusalLeavesTheCallersTransactionUsable() {
    topUp(ana, 100);
    transfer("first", ana, ben, 10);

    transaction.executeWithoutResult(status -> {
      assertThatThrownBy(() -> transfer("too-much", ana, ben, 1_000_000))
          .isInstanceOf(InsufficientFundsException.class);
      assertThatThrownBy(() -> transfer("first", ana, ben, 10))
          .isInstanceOf(DuplicateJournalEntryException.class);
      transfer("after-the-refusals", ana, ben, 40);
    });

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(50));
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(50));
  }

  @Test
  void anEntryRollsBackWithTheCallersTransaction() {
    topUp(ana, 100);

    assertThatThrownBy(() ->
            transaction.executeWithoutResult(status -> {
              transfer("undone", ana, ben, 40);
              throw new IllegalStateException("the caller failed after posting");
            }))
        .isInstanceOf(IllegalStateException.class);

    assertThat(ledger.balanceOf(ana)).isEqualTo(eur(100));
    assertThat(entries()).isEqualTo(1);
  }

  @Test
  void opposingEntriesPostedAtOnceNeitherDeadlockNorLoseMoney() throws Exception {
    List<AccountId> wallets = new ArrayList<>(List.of(ana, ben, merchant));
    for (AccountId wallet : wallets) {
      topUp(wallet, 1_000_000);
    }
    int workers = 8;
    int entriesPerWorker = 60;
    List<Future<Integer>> results = new ArrayList<>();

    try (ExecutorService executor = Executors.newFixedThreadPool(workers)) {
      for (int worker = 0; worker < workers; worker++) {
        int id = worker;
        Callable<Integer> work =
            () -> {
              Random random = new Random(id);
              for (int i = 0; i < entriesPerWorker; i++) {
                int from = random.nextInt(wallets.size());
                int to = (from + 1 + random.nextInt(wallets.size() - 1)) % wallets.size();
                transfer(id + "-" + i, wallets.get(from), wallets.get(to), 1 + random.nextInt(500));
              }
              return entriesPerWorker;
            };
        results.add(executor.submit(work));
      }
    }

    int posted = 0;
    for (Future<Integer> result : results) {
      posted += result.get();
    }
    long total = 0;
    for (AccountId wallet : wallets) {
      total += ledger.balanceOf(wallet).minor();
    }
    assertThat(posted).isEqualTo(workers * entriesPerWorker);
    assertThat(total).isEqualTo(3_000_000);
    assertThat(entries()).isEqualTo(3 + workers * entriesPerWorker);
    assertThat(integrity.check()).isEmpty();
  }

  @Test
  void identicalEntriesPostedAtOnceAreStoredOnce() throws Exception {
    topUp(ana, 1_000_000);
    int requests = 12;
    List<Future<Boolean>> results = new ArrayList<>();

    try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
      for (int i = 0; i < requests; i++) {
        Callable<Boolean> request =
            () -> {
              try {
                transfer("same-request", ana, ben, 2000);
                return true;
              } catch (DuplicateJournalEntryException duplicate) {
                return false;
              }
            };
        results.add(executor.submit(request));
      }
    }

    int accepted = 0;
    for (Future<Boolean> result : results) {
      accepted += result.get() ? 1 : 0;
    }
    assertThat(accepted).isEqualTo(1);
    assertThat(ledger.balanceOf(ben)).isEqualTo(eur(2000));
    assertThat(entries()).isEqualTo(2);
    assertThat(integrity.check()).isEmpty();
  }

  private JournalEntry topUp(AccountId wallet, long minor) {
    return ledger.post(
        new NewJournalEntry(
            "TOP_UP",
            UUID.randomUUID().toString(),
            List.of(Posting.debit(settlement, eur(minor)), Posting.credit(wallet, eur(minor)))));
  }

  private JournalEntry transfer(String reference, AccountId from, AccountId to, long minor) {
    return ledger.post(
        new NewJournalEntry(
            "TRANSFER",
            reference,
            List.of(Posting.debit(from, eur(minor)), Posting.credit(to, eur(minor)))));
  }

  private void capture(String reference, long minor, long feeMinor) {
    ledger.post(
        new NewJournalEntry(
            "CAPTURE",
            reference,
            List.of(
                Posting.debit(settlement, eur(minor)),
                Posting.credit(merchant, eur(minor - feeMinor)),
                Posting.credit(feeRevenue, eur(feeMinor)))));
  }

  private long entries() {
    return jdbc.sql("SELECT count(*) FROM journal_entry").query(Long.class).single();
  }

  private static Money eur(long minor) {
    return new Money(minor, EUR);
  }
}
