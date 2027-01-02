package dev.ironledger.ledger;

import dev.ironledger.ledger.internal.IntegrityRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Audits the books and repairs stored balances.
 *
 * <p>Postings are the truth. A stored balance is a convenience derived from them, so it can always
 * be checked against them and rebuilt from them.
 */
@Service
public class LedgerIntegrity {

  private final IntegrityRepository repository;

  LedgerIntegrity(IntegrityRepository repository) {
    this.repository = repository;
  }

  /**
   * Checks every invariant against one consistent snapshot of the ledger. Safe to run while entries
   * are being posted.
   *
   * @return every violation found; empty when the books are sound
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<InvariantViolation> check() {
    List<InvariantViolation> violations = new ArrayList<>();
    violations.addAll(repository.unbalancedEntries());
    violations.addAll(repository.unbalancedCurrencies());
    violations.addAll(repository.driftedBalances());
    violations.addAll(repository.balancesBelowFloor());
    return List.copyOf(violations);
  }

  /**
   * Recomputes every stored balance from postings and overwrites those that differ. Posting is
   * paused while this runs.
   *
   * <p>An account that has no stored balance at all is left alone, because its floor cannot be
   * recovered from postings; {@link #check()} keeps reporting it.
   *
   * @return the number of balances that were wrong
   */
  @Transactional
  public int rebuildBalances() {
    repository.blockPosting();
    return repository.overwriteDriftedBalances();
  }
}
