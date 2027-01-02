package dev.ironledger.ledger;

/** No journal entry has the given identifier. */
public final class JournalEntryNotFoundException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public JournalEntryNotFoundException(String message) {
    super(message);
  }
}
