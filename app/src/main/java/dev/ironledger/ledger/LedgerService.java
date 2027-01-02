package dev.ironledger.ledger;

import dev.ironledger.ledger.internal.BalanceRow;
import dev.ironledger.ledger.internal.LedgerRepository;
import dev.ironledger.ledger.internal.LedgerRepository.EntryHeader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only way money moves: posting a balanced journal entry, or reversing one.
 *
 * <p>Each method joins the caller's transaction, so a module can post an entry together with its
 * own writes and have both commit or neither. A refusal, which is any {@link LedgerException}, is
 * raised before anything is written and does not mark that transaction for rollback: the caller may
 * record the refusal and commit.
 */
@Service
public class LedgerService {

  /** Entry type of every reversal. Its reference is the identifier of the entry it reverses. */
  public static final String REVERSAL = "REVERSAL";

  private final LedgerRepository repository;

  LedgerService(LedgerRepository repository) {
    this.repository = repository;
  }

  /** Opens an account with a balance of zero. */
  @Transactional
  public Account open(NewAccount request) {
    return repository.insertAccount(request);
  }

  @Transactional(readOnly = true)
  public Optional<Account> findAccount(AccountId id) {
    return repository.findAccount(id);
  }

  /**
   * The stored balance, on the account's normal side: what a customer holds in a wallet, or what
   * sits in a settlement account.
   *
   * @throws AccountNotFoundException if there is no such account
   */
  @Transactional(readOnly = true)
  public Money balanceOf(AccountId id) {
    return repository
        .findBalance(id)
        .orElseThrow(() -> new AccountNotFoundException("no account " + id));
  }

  @Transactional(readOnly = true)
  public Optional<JournalEntry> findEntry(JournalEntryId id) {
    return repository.findEntry(id);
  }

  /**
   * Posts an entry and updates the balance of every account it touches.
   *
   * @throws AccountNotFoundException if a posting names an account that does not exist
   * @throws CurrencyMismatchException if a posting is not in its account's currency
   * @throws InsufficientFundsException if the entry would take an account below its floor
   * @throws DuplicateJournalEntryException if this type and reference has been posted before
   */
  @Transactional(noRollbackFor = LedgerException.class)
  public JournalEntry post(NewJournalEntry entry) {
    return write(entry.type(), entry.reference(), Optional.empty(), entry.postings())
        .orElseThrow(() ->
            new DuplicateJournalEntryException(
                "entry " + entry.type() + " " + entry.reference() + " is already posted"));
  }

  /**
   * Cancels an entry by posting its mirror image: every debit becomes a credit and every credit a
   * debit. The original stays in the books untouched.
   *
   * @throws JournalEntryNotFoundException if there is no such entry
   * @throws EntryAlreadyReversedException if the entry has been reversed before
   * @throws InsufficientFundsException if an account no longer holds what the reversal takes back
   */
  @Transactional(noRollbackFor = LedgerException.class)
  public JournalEntry reverse(JournalEntryId id) {
    JournalEntry original =
        repository
            .findEntry(id)
            .orElseThrow(() -> new JournalEntryNotFoundException("no journal entry " + id));
    List<Posting> mirrored = original.postings().stream().map(Posting::reversed).toList();
    return write(REVERSAL, id.toString(), Optional.of(id), mirrored)
        .orElseThrow(() ->
            new EntryAlreadyReversedException("journal entry " + id + " is already reversed"));
  }

  /**
   * Checks first, writes second, all while holding the balance locks. Returns empty, having written
   * nothing, when the entry is a duplicate.
   */
  private Optional<JournalEntry> write(
      String type, String reference, Optional<JournalEntryId> reverses, List<Posting> postings) {
    if (repository.entryExists(type, reference)) {
      return Optional.empty();
    }

    Map<AccountId, BalanceRow> locked =
        repository
            .lockBalances(postings.stream().map(Posting::account).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(BalanceRow::account, Function.identity()));

    Map<AccountId, Long> changes = new LinkedHashMap<>();
    for (Posting posting : postings) {
      BalanceRow row = locked.get(posting.account());
      if (row == null) {
        throw new AccountNotFoundException("no account " + posting.account());
      }
      if (!row.currency().equals(posting.amount().currency())) {
        throw new CurrencyMismatchException(
            "account "
                + posting.account()
                + " holds "
                + row.currency()
                + ", not "
                + posting.amount());
      }
      long change =
          posting.direction() == row.kind().normalSide()
              ? posting.amount().minor()
              : -posting.amount().minor();
      changes.merge(posting.account(), change, Math::addExact);
    }

    Map<AccountId, Long> newBalances = new LinkedHashMap<>();
    changes.forEach((account, change) -> {
      BalanceRow row = locked.get(account);
      long balance = Math.addExact(row.balanceMinor(), change);
      if (row.floorMinor().isPresent() && balance < row.floorMinor().getAsLong()) {
        throw new InsufficientFundsException("account " + account + " cannot go below its floor");
      }
      newBalances.put(account, balance);
    });

    Optional<EntryHeader> header = repository.insertEntry(type, reference, reverses);
    if (header.isEmpty()) {
      return Optional.empty();
    }
    JournalEntryId id = header.get().id();
    postings.forEach(posting -> repository.insertPosting(id, posting));
    newBalances.forEach(repository::setBalance);
    return Optional.of(
        new JournalEntry(id, type, reference, reverses, postings, header.get().createdAt()));
  }
}
