package dev.ironledger.ledger;

/** A property of the books that must hold at all times. */
public enum Invariant {
  /** Every entry has at least two postings, and its debits equal its credits in each currency. */
  ENTRIES_BALANCE,
  /** Across the whole ledger, debits equal credits in each currency. */
  LEDGER_BALANCES,
  /** Every stored balance equals the balance worked out from the account's postings. */
  BALANCES_MATCH_POSTINGS,
  /** No account is below its floor. */
  BALANCES_RESPECT_FLOORS
}
