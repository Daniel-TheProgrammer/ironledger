package dev.ironledger.testing;

import java.nio.file.Path;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * One PostgreSQL 18 for the whole test run, set up the way a real deployment is: the roles come
 * from the same script the Compose stack uses, the migrations run as the migration role, and the
 * application connects as the unprivileged application role.
 */
public final class TestDatabase {

  public static final String MIGRATION_ROLE = "ironledger_migrator";
  public static final String APPLICATION_ROLE = "ironledger_app";

  private static final String SUPERUSER = "postgres";
  private static final String SUPERUSER_PASSWORD = UUID.randomUUID().toString();
  private static final String MIGRATION_PASSWORD = UUID.randomUUID().toString();
  private static final String APPLICATION_PASSWORD = UUID.randomUUID().toString();

  /** Relative to the {@code app} module, which is where Maven runs the tests. */
  private static final Path ROLES_SCRIPT =
      Path.of("..", "deploy", "postgres", "init", "10-roles.sql");

  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:18-alpine")
          .withDatabaseName("ironledger")
          .withUsername(SUPERUSER)
          .withPassword(SUPERUSER_PASSWORD)
          .withCopyToContainer(
              Transferable.of(MIGRATION_PASSWORD), "/run/secrets/postgres/migrator.password")
          .withCopyToContainer(
              Transferable.of(APPLICATION_PASSWORD), "/run/secrets/postgres/app.password")
          .withCopyFileToContainer(
              MountableFile.forHostPath(ROLES_SCRIPT), "/docker-entrypoint-initdb.d/10-roles.sql");

  static {
    POSTGRES.start();
  }

  private TestDatabase() {}

  /** Points the application at this database with the credentials each part is meant to have. */
  public static void register(DynamicPropertyRegistry registry) {
    registry.add("ironledger.db.url", POSTGRES::getJdbcUrl);
    registry.add("ironledger.db.username", () -> APPLICATION_ROLE);
    registry.add("ironledger.db.password", () -> APPLICATION_PASSWORD);
    registry.add("spring.flyway.enabled", () -> true);
    registry.add("spring.flyway.user", () -> MIGRATION_ROLE);
    registry.add("spring.flyway.password", () -> MIGRATION_PASSWORD);
  }

  /** A connection that can do anything, for planting states the application role cannot create. */
  public static JdbcClient asSuperuser() {
    return JdbcClient.create(
        new DriverManagerDataSource(POSTGRES.getJdbcUrl(), SUPERUSER, SUPERUSER_PASSWORD));
  }

  /** Empties the ledger, so that each test starts from nothing. */
  public static void emptyLedger() {
    asSuperuser().sql("TRUNCATE posting, journal_entry, account_balance, account").update();
  }
}
