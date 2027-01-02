package dev.ironledger.ledger;

import java.util.Objects;
import java.util.UUID;

/** Identifies a journal entry. */
public record JournalEntryId(UUID value) {

  public JournalEntryId {
    Objects.requireNonNull(value, "value");
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
