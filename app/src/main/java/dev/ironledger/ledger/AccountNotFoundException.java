package dev.ironledger.ledger;

/** A posting names an account that does not exist. */
public final class AccountNotFoundException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public AccountNotFoundException(String message) {
    super(message);
  }
}
