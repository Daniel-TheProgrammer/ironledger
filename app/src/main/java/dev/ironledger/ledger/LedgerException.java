package dev.ironledger.ledger;

/** A request the ledger refused. Every subtype is a business rejection, not a fault. */
public abstract sealed class LedgerException extends RuntimeException
    permits AccountNotFoundException,
        CurrencyMismatchException,
        DuplicateJournalEntryException,
        EntryAlreadyReversedException,
        InsufficientFundsException,
        JournalEntryNotFoundException,
        UnbalancedEntryException {

  private static final long serialVersionUID = 1L;

  protected LedgerException(String message) {
    super(message);
  }
}
