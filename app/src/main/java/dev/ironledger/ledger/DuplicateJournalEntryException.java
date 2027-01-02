package dev.ironledger.ledger;

/** An entry with the same type and reference has already been posted. */
public final class DuplicateJournalEntryException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public DuplicateJournalEntryException(String message) {
    super(message);
  }
}
