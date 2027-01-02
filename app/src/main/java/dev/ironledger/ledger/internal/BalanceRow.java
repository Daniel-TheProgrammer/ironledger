package dev.ironledger.ledger.internal;

import dev.ironledger.ledger.AccountId;
import dev.ironledger.ledger.AccountKind;
import java.util.Currency;
import java.util.OptionalLong;

/**
 * An account's stored balance, read while holding its row lock.
 *
 * @param floorMinor the lowest balance allowed; empty for no floor
 */
public record BalanceRow(
    AccountId account,
    AccountKind kind,
    Currency currency,
    long balanceMinor,
    OptionalLong floorMinor) {}
