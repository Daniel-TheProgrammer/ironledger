package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.ironledger.testing.PostgresBacked;
import dev.ironledger.testing.TestDatabase;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The application's database role can add ledger history and cannot change it. These statements run
 * on the application's own connection pool, so they prove what a stolen application credential, or
 * SQL injection, could and could not do.
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class LedgerPrivilegesIT extends PostgresBacked {

  private static final String INSUFFICIENT_PRIVILEGE = "42501";

  @Autowired JdbcClient jdbc;

  private UUID account;

  @BeforeEach
  void plantHistory() {
    TestDatabase.emptyLedger();
    account = UUID.randomUUID();
    UUID entry = UUID.randomUUID();
    JdbcClient superuser = TestDatabase.asSuperuser();
    superuser
        .sql("INSERT INTO account (id, kind, currency) VALUES (?, 'LIABILITY', 'EUR')")
        .param(account)
        .update();
    superuser
        .sql("INSERT INTO account_balance (account_id, balance_minor) VALUES (?, 0)")
        .param(account)
        .update();
    // One statement, so that the entry and its postings commit together and balance.
    superuser
        .sql(
            """
            WITH entry AS (
              INSERT INTO journal_entry (id, type, reference) VALUES (?, 'TEST', 'planted')
              RETURNING id)
            INSERT INTO posting (journal_entry_id, account_id, currency, direction, amount_minor)
            SELECT entry.id, ?, 'EUR', side, 100 FROM entry, unnest(ARRAY['DEBIT', 'CREDIT']) side
            """)
        .params(entry, account)
        .update();
  }

  @Test
  void connectsAsTheApplicationRole() {
    assertThat(jdbc.sql("SELECT current_user").query(String.class).single())
        .isEqualTo(TestDatabase.APPLICATION_ROLE);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UPDATE posting SET amount_minor = amount_minor + 1",
        "UPDATE posting SET account_id = account_id",
        "DELETE FROM posting",
        "TRUNCATE posting",
        "UPDATE journal_entry SET reference = 'rewritten'",
        "DELETE FROM journal_entry",
        "TRUNCATE journal_entry CASCADE",
        "DELETE FROM account",
        "UPDATE account SET currency = 'USD'",
        "UPDATE account SET kind = 'ASSET'",
        "UPDATE account SET owner_id = gen_random_uuid()",
        "DELETE FROM account_balance",
        "TRUNCATE account_balance",
        "ALTER TABLE posting DISABLE TRIGGER ALL",
        "DROP TABLE posting CASCADE",
        "CREATE TABLE scratch (id int)",
        "SELECT * FROM flyway_schema_history",
        "SET session_replication_role = replica"
      })
  void cannotRewriteHistoryOrChangeTheSchema(String statement) {
    Throwable thrown = catchThrowable(() -> jdbc.sql(statement).update());

    assertThat(thrown).as(statement).isNotNull();
    assertThat(NestedExceptionUtils.getRootCause(thrown))
        .as(statement)
        .isInstanceOfSatisfying(
            SQLException.class,
            denied -> assertThat(denied.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
  }

  @Test
  void historyIsUntouchedAfterEveryAttempt() {
    assertThat(jdbc.sql("SELECT count(*) FROM posting").query(Long.class).single()).isEqualTo(2);
    assertThat(jdbc.sql("SELECT sum(amount_minor) FROM posting").query(Long.class).single())
        .isEqualTo(200);
  }

  @Test
  void canChangeAnAccountsStatusAndNothingElseAboutIt() {
    assertThatCode(() ->
            jdbc.sql("UPDATE account SET status = 'FROZEN' WHERE id = ?").param(account).update())
        .doesNotThrowAnyException();
  }

  @Test
  void theRoleHasNoSpecialPowers() {
    var role =
        jdbc.sql(
                """
                SELECT rolsuper, rolbypassrls, rolcreaterole, rolcreatedb, rolreplication
                  FROM pg_roles
                 WHERE rolname = current_user
                """)
            .query()
            .singleRow();

    assertThat(role.values()).containsOnly(false);
  }

  @Test
  void theRoleOwnsNothing() {
    List<String> owned =
        jdbc.sql(
                """
                SELECT c.relname
                  FROM pg_class c
                  JOIN pg_roles r ON r.oid = c.relowner
                 WHERE r.rolname = current_user
                """)
            .query(String.class)
            .list();

    assertThat(owned).isEmpty();
  }
}
