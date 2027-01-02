package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The balancing rule, checked against generated entries. Every run uses the same seeds, so a
 * failure reproduces; the seed is part of the failure message.
 */
class NewJournalEntryTests {

  private static final String[] CURRENCIES = {"EUR", "USD", "JPY", "KWD"};
  private static final int GENERATED_CASES = 2_000;

  @Test
  void acceptsAnyBalancedEntry() {
    for (int seed = 0; seed < GENERATED_CASES; seed++) {
      List<Posting> postings = balancedPostings(new Random(seed));

      assertThatCode(() -> new NewJournalEntry("TEST", "ref", postings))
          .as("seed %d: %s", seed, postings)
          .doesNotThrowAnyException();
    }
  }

  @Test
  void rejectsAnyEntryThatIsOffByAnyAmount() {
    for (int seed = 0; seed < GENERATED_CASES; seed++) {
      Random random = new Random(seed);
      List<Posting> postings = new ArrayList<>(balancedPostings(random));
      Posting extra = posting(random, CURRENCIES[random.nextInt(CURRENCIES.length)]);
      postings.add(random.nextInt(postings.size() + 1), extra);

      assertThatThrownBy(() -> new NewJournalEntry("TEST", "ref", postings))
          .as("seed %d: %s", seed, postings)
          .isInstanceOf(UnbalancedEntryException.class)
          .hasMessageContaining(extra.amount().toString());
    }
  }

  @Test
  void balancesEachCurrencySeparately() {
    AccountId a = account();
    AccountId b = account();

    assertThatThrownBy(() ->
            new NewJournalEntry(
                "TEST",
                "ref",
                List.of(
                    Posting.debit(a, Money.of(100, "EUR")),
                    Posting.credit(b, Money.of(100, "USD")))))
        .isInstanceOf(UnbalancedEntryException.class);
  }

  @Test
  void needsAtLeastTwoPostings() {
    assertThatThrownBy(() -> new NewJournalEntry("TEST", "ref", List.of()))
        .isInstanceOf(UnbalancedEntryException.class);
    assertThatThrownBy(() ->
            new NewJournalEntry(
                "TEST", "ref", List.of(Posting.debit(account(), Money.of(1, "EUR")))))
        .isInstanceOf(UnbalancedEntryException.class);
  }

  @Test
  void needsATypeAndAReference() {
    List<Posting> postings = balancedPostings(new Random(1));

    assertThatThrownBy(() -> new NewJournalEntry(" ", "ref", postings))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new NewJournalEntry("TEST", "", postings))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new NewJournalEntry(null, "ref", postings))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void keepsItsOwnCopyOfThePostings() {
    List<Posting> postings = new ArrayList<>(balancedPostings(new Random(1)));
    NewJournalEntry entry = new NewJournalEntry("TEST", "ref", postings);
    int size = postings.size();

    postings.clear();

    assertThat(entry.postings()).hasSize(size);
  }

  /** One to three currencies, each with debits split one way and credits another. */
  private static List<Posting> balancedPostings(Random random) {
    List<Posting> postings = new ArrayList<>();
    int currencies = 1 + random.nextInt(3);
    for (int i = 0; i < currencies; i++) {
      String currency = CURRENCIES[(random.nextInt(CURRENCIES.length) + i) % CURRENCIES.length];
      long total = 1 + random.nextLong(1_000_000_000_000L);
      for (long part : split(random, total)) {
        postings.add(Posting.debit(account(), Money.of(part, currency)));
      }
      for (long part : split(random, total)) {
        postings.add(Posting.credit(account(), Money.of(part, currency)));
      }
    }
    Collections.shuffle(postings, random);
    return postings;
  }

  /** Splits a total into one to four positive parts. */
  private static List<Long> split(Random random, long total) {
    List<Long> parts = new ArrayList<>();
    long remaining = total;
    int pieces = 1 + random.nextInt(4);
    for (int i = 1; i < pieces && remaining > 1; i++) {
      long part = 1 + random.nextLong(remaining - 1);
      parts.add(part);
      remaining -= part;
    }
    parts.add(remaining);
    return parts;
  }

  private static Posting posting(Random random, String currency) {
    Money amount = Money.of(1 + random.nextLong(1_000_000), currency);
    return random.nextBoolean()
        ? Posting.debit(account(), amount)
        : Posting.credit(account(), amount);
  }

  private static AccountId account() {
    return new AccountId(UUID.randomUUID());
  }
}
