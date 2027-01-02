package dev.ironledger.ledger.internal;

import dev.ironledger.ledger.Account;
import dev.ironledger.ledger.AccountId;
import dev.ironledger.ledger.AccountKind;
import dev.ironledger.ledger.AccountStatus;
import dev.ironledger.ledger.Direction;
import dev.ironledger.ledger.JournalEntry;
import dev.ironledger.ledger.JournalEntryId;
import dev.ironledger.ledger.Money;
import dev.ironledger.ledger.NewAccount;
import dev.ironledger.ledger.Posting;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Every SQL statement the ledger runs against its own tables. The statements are written out in
 * full so that each lock and each write can be reviewed. All values are bound as parameters.
 */
@Repository
public class LedgerRepository {

  private final JdbcClient jdbc;

  LedgerRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Account insertAccount(NewAccount request) {
    Account account =
        jdbc.sql(
                """
                INSERT INTO account (id, owner_id, kind, currency)
                VALUES (uuidv7(), :owner, :kind, :currency)
                RETURNING id, owner_id, kind, currency, status, created_at
                """)
            .param("owner", request.owner().orElse(null), Types.OTHER)
            .param("kind", request.kind().name())
            .param("currency", request.currency().getCurrencyCode())
            .query(LedgerRepository::account)
            .single();
    jdbc.sql(
            """
            INSERT INTO account_balance (account_id, balance_minor, min_minor)
            VALUES (:account, 0, :floor)
            """)
        .param("account", account.id().value())
        .param("floor", boxed(request.floorMinor()), Types.BIGINT)
        .update();
    return account;
  }

  public Optional<Account> findAccount(AccountId id) {
    return jdbc.sql(
            """
            SELECT id, owner_id, kind, currency, status, created_at
              FROM account
             WHERE id = :id
            """)
        .param("id", id.value())
        .query(LedgerRepository::account)
        .optional();
  }

  public Optional<Money> findBalance(AccountId id) {
    return jdbc.sql(
            """
            SELECT b.balance_minor, a.currency
              FROM account_balance b
              JOIN account a ON a.id = b.account_id
             WHERE b.account_id = :id
            """)
        .param("id", id.value())
        .query((rs, row) -> Money.of(rs.getLong("balance_minor"), rs.getString("currency")))
        .optional();
  }

  /**
   * Locks the balance rows of the given accounts until the transaction ends, and returns them.
   *
   * <p>Rows are locked in account ID order. Two entries that touch the same accounts therefore
   * always lock them in the same order, which is what prevents the A-to-B and B-to-A deadlock.
   * Accounts that do not exist are simply absent from the result.
   */
  public List<BalanceRow> lockBalances(Collection<AccountId> accounts) {
    return jdbc.sql(
            """
            SELECT b.account_id, a.kind, a.currency, b.balance_minor, b.min_minor
              FROM account_balance b
              JOIN account a ON a.id = b.account_id
             WHERE b.account_id IN (:accounts)
             ORDER BY b.account_id
               FOR UPDATE OF b
            """)
        .param("accounts", accounts.stream().map(AccountId::value).toList())
        .query(LedgerRepository::balanceRow)
        .list();
  }

  public boolean entryExists(String type, String reference) {
    return jdbc.sql(
            """
            SELECT EXISTS (
              SELECT 1 FROM journal_entry WHERE type = :type AND reference = :reference)
            """)
        .param("type", type)
        .param("reference", reference)
        .query(Boolean.class)
        .single();
  }

  /**
   * Inserts the entry header, or returns empty when the entry is a duplicate: the same type and
   * reference was posted before, or the entry it reverses has already been reversed. A duplicate
   * writes nothing and leaves the transaction usable.
   */
  public Optional<EntryHeader> insertEntry(
      String type, String reference, Optional<JournalEntryId> reverses) {
    return jdbc.sql(
            """
            INSERT INTO journal_entry (id, type, reference, reverses_id)
            VALUES (uuidv7(), :type, :reference, :reverses)
            ON CONFLICT DO NOTHING
            RETURNING id, created_at
            """)
        .param("type", type)
        .param("reference", reference)
        .param("reverses", reverses.map(JournalEntryId::value).orElse(null), Types.OTHER)
        .query((rs, row) ->
            new EntryHeader(new JournalEntryId(rs.getObject("id", UUID.class)), createdAt(rs)))
        .optional();
  }

  public void insertPosting(JournalEntryId entry, Posting posting) {
    jdbc.sql(
            """
            INSERT INTO posting (journal_entry_id, account_id, currency, direction, amount_minor)
            VALUES (:entry, :account, :currency, :direction, :amount)
            """)
        .param("entry", entry.value())
        .param("account", posting.account().value())
        .param("currency", posting.amount().currency().getCurrencyCode())
        .param("direction", posting.direction().name())
        .param("amount", posting.amount().minor())
        .update();
  }

  /** Changes a stored balance. The caller must hold the row lock from {@link #lockBalances}. */
  public void setBalance(AccountId account, long balanceMinor) {
    jdbc.sql("UPDATE account_balance SET balance_minor = :balance WHERE account_id = :account")
        .param("balance", balanceMinor)
        .param("account", account.value())
        .update();
  }

  public Optional<JournalEntry> findEntry(JournalEntryId id) {
    return jdbc.sql(
            """
            SELECT id, type, reference, reverses_id, created_at
              FROM journal_entry
             WHERE id = :id
            """)
        .param("id", id.value())
        .query((rs, row) ->
            new JournalEntry(
                id,
                rs.getString("type"),
                rs.getString("reference"),
                Optional.ofNullable(rs.getObject("reverses_id", UUID.class))
                    .map(JournalEntryId::new),
                findPostings(id),
                createdAt(rs)))
        .optional();
  }

  private List<Posting> findPostings(JournalEntryId entry) {
    return jdbc.sql(
            """
            SELECT account_id, currency, direction, amount_minor
              FROM posting
             WHERE journal_entry_id = :entry
             ORDER BY id
            """)
        .param("entry", entry.value())
        .query((rs, row) ->
            new Posting(
                new AccountId(rs.getObject("account_id", UUID.class)),
                Direction.valueOf(rs.getString("direction")),
                Money.of(rs.getLong("amount_minor"), rs.getString("currency"))))
        .list();
  }

  private static Account account(ResultSet rs, int row) throws SQLException {
    return new Account(
        new AccountId(rs.getObject("id", UUID.class)),
        Optional.ofNullable(rs.getObject("owner_id", UUID.class)),
        AccountKind.valueOf(rs.getString("kind")),
        Currency.getInstance(rs.getString("currency")),
        AccountStatus.valueOf(rs.getString("status")),
        createdAt(rs));
  }

  private static BalanceRow balanceRow(ResultSet rs, int row) throws SQLException {
    Long floor = rs.getObject("min_minor", Long.class);
    return new BalanceRow(
        new AccountId(rs.getObject("account_id", UUID.class)),
        AccountKind.valueOf(rs.getString("kind")),
        Currency.getInstance(rs.getString("currency")),
        rs.getLong("balance_minor"),
        floor == null ? OptionalLong.empty() : OptionalLong.of(floor));
  }

  private static Instant createdAt(ResultSet rs) throws SQLException {
    return rs.getObject("created_at", OffsetDateTime.class).toInstant();
  }

  private static Long boxed(OptionalLong value) {
    return value.isPresent() ? value.getAsLong() : null;
  }

  /** What the database assigned to a newly inserted entry. */
  public record EntryHeader(JournalEntryId id, Instant createdAt) {}
}
