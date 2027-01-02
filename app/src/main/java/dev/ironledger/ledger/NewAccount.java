package dev.ironledger.ledger;

import java.util.Currency;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * A request to open an account.
 *
 * @param owner the customer or merchant the account belongs to; empty for a system account
 * @param floorMinor the lowest balance the account may reach, in minor units; empty for no floor
 */
public record NewAccount(
    Optional<UUID> owner, AccountKind kind, Currency currency, OptionalLong floorMinor) {

  public NewAccount {
    Objects.requireNonNull(owner, "owner");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(floorMinor, "floorMinor");
    // Validates that the currency has minor units.
    Money.zero(currency);
  }

  /** An account held for a customer or merchant. Its balance can never go below zero. */
  public static NewAccount ownedBy(UUID owner, AccountKind kind, Currency currency) {
    Objects.requireNonNull(owner, "owner");
    return new NewAccount(Optional.of(owner), kind, currency, OptionalLong.of(0));
  }

  /** An account Ironledger keeps for itself, such as bank settlement. It has no floor. */
  public static NewAccount system(AccountKind kind, Currency currency) {
    return new NewAccount(Optional.empty(), kind, currency, OptionalLong.empty());
  }
}
