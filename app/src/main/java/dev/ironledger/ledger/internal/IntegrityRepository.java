package dev.ironledger.ledger.internal;

import dev.ironledger.ledger.Invariant;
import dev.ironledger.ledger.InvariantViolation;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The queries that audit the books, and the one statement that repairs stored balances. */
@Repository
public class IntegrityRepository {

  private static final String DEBITS_MINUS_CREDITS =
      "sum(CASE p.direction WHEN 'DEBIT' THEN p.amount_minor ELSE -p.amount_minor END)";

  private final JdbcClient jdbc;

  IntegrityRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<InvariantViolation> unbalancedEntries() {
    return jdbc.sql(
            """
            SELECT e.id::text AS subject,
                   'type ' || e.type || ', reference ' || e.reference AS detail
              FROM journal_entry e
             WHERE (SELECT count(*) FROM posting p WHERE p.journal_entry_id = e.id) < 2
                OR EXISTS (
                     SELECT 1
                       FROM posting p
                      WHERE p.journal_entry_id = e.id
                      GROUP BY p.currency
                     HAVING %s <> 0)
             ORDER BY e.id
            """
                .formatted(DEBITS_MINUS_CREDITS))
        .query(violation(Invariant.ENTRIES_BALANCE))
        .list();
  }

  public List<InvariantViolation> unbalancedCurrencies() {
    return jdbc.sql(
            """
            SELECT p.currency::text AS subject,
                   'debits exceed credits by ' || %1$s || ' minor units' AS detail
              FROM posting p
             GROUP BY p.currency
            HAVING %1$s <> 0
             ORDER BY p.currency
            """
                .formatted(DEBITS_MINUS_CREDITS))
        .query(violation(Invariant.LEDGER_BALANCES))
        .list();
  }

  public List<InvariantViolation> driftedBalances() {
    return jdbc.sql(
            """
            SELECT c.account_id::text AS subject,
                   'stored ' || COALESCE(b.balance_minor::text, 'nothing')
                     || ', postings give ' || c.balance_minor AS detail
              FROM computed_balance c
              LEFT JOIN account_balance b ON b.account_id = c.account_id
             WHERE b.balance_minor IS DISTINCT FROM c.balance_minor
             ORDER BY c.account_id
            """)
        .query(violation(Invariant.BALANCES_MATCH_POSTINGS))
        .list();
  }

  public List<InvariantViolation> balancesBelowFloor() {
    return jdbc.sql(
            """
            SELECT account_id::text AS subject,
                   'balance ' || balance_minor || ' is below floor ' || min_minor AS detail
              FROM account_balance
             WHERE balance_minor < min_minor
             ORDER BY account_id
            """)
        .query(violation(Invariant.BALANCES_RESPECT_FLOORS))
        .list();
  }

  /**
   * Stops every posting until this transaction ends. A posting takes row locks on {@code
   * account_balance} before it writes anything, and this lock conflicts with those, so once it is
   * granted no entry is half-way through and none can start.
   */
  public void blockPosting() {
    jdbc.sql("LOCK TABLE account_balance IN EXCLUSIVE MODE").update();
  }

  /** Overwrites each stored balance that differs from its postings. Returns how many it changed. */
  public int overwriteDriftedBalances() {
    return jdbc.sql(
            """
            UPDATE account_balance b
               SET balance_minor = c.balance_minor
              FROM computed_balance c
             WHERE c.account_id = b.account_id
               AND b.balance_minor <> c.balance_minor
            """)
        .update();
  }

  private static RowMapper<InvariantViolation> violation(Invariant invariant) {
    return (rs, row) ->
        new InvariantViolation(invariant, rs.getString("subject"), rs.getString("detail"));
  }
}
