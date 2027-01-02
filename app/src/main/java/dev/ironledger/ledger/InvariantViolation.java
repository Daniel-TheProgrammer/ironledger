package dev.ironledger.ledger;

import java.util.Objects;

/**
 * One place where the books break an invariant.
 *
 * @param subject what is wrong: a journal entry ID, an account ID or a currency code
 * @param detail the numbers that disagree, for the operator who investigates
 */
public record InvariantViolation(Invariant invariant, String subject, String detail) {

  public InvariantViolation {
    Objects.requireNonNull(invariant, "invariant");
    Objects.requireNonNull(subject, "subject");
    Objects.requireNonNull(detail, "detail");
  }
}
