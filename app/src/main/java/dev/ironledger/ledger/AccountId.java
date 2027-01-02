package dev.ironledger.ledger;

import java.util.Objects;
import java.util.UUID;

/** Identifies a ledger account. */
public record AccountId(UUID value) {

  public AccountId {
    Objects.requireNonNull(value, "value");
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
