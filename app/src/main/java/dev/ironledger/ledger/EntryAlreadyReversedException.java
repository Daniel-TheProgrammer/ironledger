package dev.ironledger.ledger;

/** The journal entry has already been reversed. An entry can be reversed once. */
public final class EntryAlreadyReversedException extends LedgerException {

  private static final long serialVersionUID = 1L;

  public EntryAlreadyReversedException(String message) {
    super(message);
  }
}
