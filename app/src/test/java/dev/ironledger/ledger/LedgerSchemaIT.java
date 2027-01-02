package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ironledger.testing.PostgresBacked;
import dev.ironledger.testing.TestDatabase;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What PostgreSQL refuses on its own. Every statement here goes straight to the database as the
 * application role, bypassing the Java checks, which is what a bug in the application would do.
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class LedgerSchemaIT extends PostgresBacked {

  @Autowired JdbcClient jdbc;
  @Autowired TransactionTemplate transaction;

  private UUID ana;
  private UUID ben;

  @BeforeEach
  void openAccounts() {
    TestDatabase.emptyLedger();
    ana = insertAccount("LIABILITY", "EUR");
    ben = insertAccount("LIABILITY", "EUR");
  }

  @Test
  void commitAcceptsABalancedEntry() {
    assertThatCode(() ->
            transaction.executeWithoutResult(status -> {
              UUID entry = insertEntry("TRANSFER", "ok");
              insertPosting(entry, ana, "EUR", "DEBIT", 2000);
              insertPosting(entry, ben, "EUR", "CREDIT", 2000);
            }))
        .doesNotThrowAnyException();
    assertThat(count("posting")).isEqualTo(2);
  }

  @Test
  void commitRejectsAnEntryWhoseDebitsAndCreditsDiffer() {
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(status -> {
              UUID entry = insertEntry("TRANSFER", "off-by-one");
              insertPosting(entry, ana, "EUR", "DEBIT", 2000);
              insertPosting(entry, ben, "EUR", "CREDIT", 1999);
            }))
        .rootCause()
        .hasMessageContaining("is not balanced");
    assertNothingWasStored();
  }

  @Test
  void commitRejectsAnEntryWithASinglePosting() {
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(
                status -> insertPosting(insertEntry("TOP_UP", "one"), ana, "EUR", "CREDIT", 1)))
        .rootCause()
        .hasMessageContaining("is not balanced");
    assertNothingWasStored();
  }

  @Test
  void commitRejectsAnEntryWithNoPostings() {
    assertThatThrownBy(
            () -> transaction.executeWithoutResult(status -> insertEntry("EMPTY", "none")))
        .rootCause()
        .hasMessageContaining("is not balanced");
    assertNothingWasStored();
  }

  @Test
  void commitRejectsAnEntryThatOnlyBalancesAcrossCurrencies() {
    UUID dollars = insertAccount("LIABILITY", "USD");

    assertThatThrownBy(() ->
            transaction.executeWithoutResult(status -> {
              UUID entry = insertEntry("TRANSFER", "mixed");
              insertPosting(entry, ana, "EUR", "DEBIT", 100);
              insertPosting(entry, dollars, "USD", "CREDIT", 100);
            }))
        .rootCause()
        .hasMessageContaining("is not balanced");
    assertNothingWasStored();
  }

  @Test
  void aPostingMustBeInItsAccountsCurrency() {
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(status -> {
              UUID entry = insertEntry("TRANSFER", "wrong-currency");
              insertPosting(entry, ana, "USD", "DEBIT", 100);
              insertPosting(entry, ben, "USD", "CREDIT", 100);
            }))
        .isInstanceOf(DataIntegrityViolationException.class)
        .rootCause()
        .hasMessageContaining("foreign key");
  }

  @Test
  void aPostingAmountMustBePositive() {
    assertThatThrownBy(() ->
            transaction.executeWithoutResult(
                status -> insertPosting(insertEntry("TRANSFER", "zero"), ana, "EUR", "DEBIT", 0)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void theSameBusinessEventCannotBePostedTwice() {
    transaction.executeWithoutResult(status -> {
      UUID entry = insertEntry("TRANSFER", "once");
      insertPosting(entry, ana, "EUR", "DEBIT", 1);
      insertPosting(entry, ben, "EUR", "CREDIT", 1);
    });

    assertThatThrownBy(() -> insertEntry("TRANSFER", "once"))
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void aBalanceCannotGoBelowItsFloor() {
    assertThatThrownBy(() ->
            jdbc.sql("UPDATE account_balance SET balance_minor = -1 WHERE account_id = ?")
                .param(ana)
                .update())
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void assertNothingWasStored() {
    assertThat(count("journal_entry")).isZero();
    assertThat(count("posting")).isZero();
  }

  private long count(String table) {
    return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
  }

  private UUID insertAccount(String kind, String currency) {
    UUID id = UUID.randomUUID();
    jdbc.sql("INSERT INTO account (id, kind, currency) VALUES (?, ?, ?)")
        .params(id, kind, currency)
        .update();
    jdbc.sql("INSERT INTO account_balance (account_id, balance_minor) VALUES (?, 0)")
        .param(id)
        .update();
    return id;
  }

  private UUID insertEntry(String type, String reference) {
    UUID id = UUID.randomUUID();
    jdbc.sql("INSERT INTO journal_entry (id, type, reference) VALUES (?, ?, ?)")
        .params(id, type, reference)
        .update();
    return id;
  }

  private void insertPosting(
      UUID entry, UUID account, String currency, String direction, long amountMinor) {
    jdbc.sql(
            """
            INSERT INTO posting (journal_entry_id, account_id, currency, direction, amount_minor)
            VALUES (?, ?, ?, ?, ?)
            """)
        .params(entry, account, currency, direction, amountMinor)
        .update();
  }
}
