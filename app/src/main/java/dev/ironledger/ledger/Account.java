package dev.ironledger.ledger;

import java.time.Instant;
import java.util.Currency;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A ledger account. It holds exactly one currency for its whole life.
 *
 * @param owner the customer or merchant the account belongs to; empty for a system account
 */
public record Account(
    AccountId id,
    Optional<UUID> owner,
    AccountKind kind,
    Currency currency,
    AccountStatus status,
    Instant createdAt) {

  public Account {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(owner, "owner");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(currency, "currency");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
  }
}
