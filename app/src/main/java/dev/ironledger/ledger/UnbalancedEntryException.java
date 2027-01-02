package dev.ironledger.ledger;

/** Debits and credits do not match, or the entry has fewer than two postings. */
public final class UnbalancedEntryException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public UnbalancedEntryException(String message) {
    super(message);
  }
}
