package dev.ironledger.ledger;

import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A journal entry that has not been posted yet.
 *
 * <p>It cannot be constructed unless it balances: at least two postings, and for every currency
 * total debits equal total credits. PostgreSQL checks the same rule again at commit.
 *
 * @param type what kind of business event this is, such as {@code TRANSFER}
 * @param reference the caller's identifier for the event; unique within a type, which makes a
 *     duplicate impossible to post
 */
public record NewJournalEntry(String type, String reference, List<Posting> postings) {

  public NewJournalEntry {
    requireText(type, "type");
    requireText(reference, "reference");
    postings = List.copyOf(postings);
    if (postings.size() < 2) {
      throw new UnbalancedEntryException(
          "a journal entry needs at least two postings, got " + postings.size());
    }
    Map<Currency, Long> debitsMinusCredits = new HashMap<>();
    for (Posting posting : postings) {
      long signed =
          posting.direction() == Direction.DEBIT
              ? posting.amount().minor()
              : -posting.amount().minor();
      debitsMinusCredits.merge(posting.amount().currency(), signed, Math::addExact);
    }
    debitsMinusCredits.forEach((currency, difference) -> {
      if (difference != 0) {
        throw new UnbalancedEntryException(
            "debits and credits differ by "
                + new Money(Math.absExact(difference), currency)
                + " in journal entry");
      }
    });
  }

  private static void requireText(String value, String name) {
    Objects.requireNonNull(value, name);
    if (value.isBlank()) {
      throw new IllegalArgumentException(name + " must not be blank");
    }
  }
}
