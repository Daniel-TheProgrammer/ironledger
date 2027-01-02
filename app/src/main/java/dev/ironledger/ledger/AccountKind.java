package dev.ironledger.ledger;

/**
 * What an account represents in the books. The kind decides which side increases its balance: a
 * customer wallet is a liability, because Ironledger owes that money, so credits increase it.
 */
public enum AccountKind {
  ASSET(Direction.DEBIT),
  LIABILITY(Direction.CREDIT),
  REVENUE(Direction.CREDIT),
  EXPENSE(Direction.DEBIT);

  private final Direction normalSide;

  AccountKind(Direction normalSide) {
    this.normalSide = normalSide;
  }

  /** The side on which a posting increases the balance of an account of this kind. */
  public Direction normalSide() {
    return normalSide;
  }
}
