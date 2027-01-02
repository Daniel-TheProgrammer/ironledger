package dev.ironledger.ledger;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A posted journal entry. It is permanent: a mistake is corrected by posting a reversing entry,
 * never by editing this one.
 *
 * @param reverses the entry this one cancels, when it is a reversal
 */
public record JournalEntry(
    JournalEntryId id,
    String type,
    String reference,
    Optional<JournalEntryId> reverses,
    List<Posting> postings,
    Instant createdAt) {

  public JournalEntry {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(reference, "reference");
    Objects.requireNonNull(reverses, "reverses");
    Objects.requireNonNull(createdAt, "createdAt");
    postings = List.copyOf(postings);
  }
}
