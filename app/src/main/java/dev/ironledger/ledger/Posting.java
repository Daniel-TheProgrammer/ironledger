package dev.ironledger.ledger;

import java.util.Objects;

/**
 * One side of a journal entry: an amount debited from or credited to one account.
 *
 * @param amount always positive; the direction carries the sign
 */
public record Posting(AccountId account, Direction direction, Money amount) {

  public Posting {
    Objects.requireNonNull(account, "account");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(amount, "amount");
    if (!amount.isPositive()) {
      throw new IllegalArgumentException("a posting amount must be positive, got " + amount);
    }
  }

  public static Posting debit(AccountId account, Money amount) {
    return new Posting(account, Direction.DEBIT, amount);
  }

  public static Posting credit(AccountId account, Money amount) {
    return new Posting(account, Direction.CREDIT, amount);
  }

  /** The same amount on the other side of the same account. */
  public Posting reversed() {
    return new Posting(account, direction.opposite(), amount);
  }
}
