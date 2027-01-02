package dev.ironledger.ledger;

/** The entry would take an account below its floor. */
public final class InsufficientFundsException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public InsufficientFundsException(String message) {
    super(message);
  }
}
