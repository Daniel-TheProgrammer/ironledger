package dev.ironledger.ledger;

/** Amounts in different currencies were combined, or a posting is not in its account's currency. */
public final class CurrencyMismatchException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public CurrencyMismatchException(String message) {
    super(message);
  }
}
