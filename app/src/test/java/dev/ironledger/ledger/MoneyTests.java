package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Currency;
import org.junit.jupiter.api.Test;

class MoneyTests {

  private static final Currency EUR = Currency.getInstance("EUR");

  @Test
  void addsAndSubtractsInMinorUnits() {
    assertThat(Money.of(1999, "EUR").plus(Money.of(1, "EUR"))).isEqualTo(Money.of(2000, "EUR"));
    assertThat(Money.of(2000, "EUR").minus(Money.of(2500, "EUR"))).isEqualTo(Money.of(-500, "EUR"));
  }

  @Test
  void overflowThrowsInsteadOfWrapping() {
    Money largest = Money.of(Long.MAX_VALUE, "EUR");
    Money smallest = Money.of(Long.MIN_VALUE, "EUR");

    assertThatThrownBy(() -> largest.plus(Money.of(1, "EUR")))
        .isInstanceOf(ArithmeticException.class);
    assertThatThrownBy(() -> smallest.minus(Money.of(1, "EUR")))
        .isInstanceOf(ArithmeticException.class);
  }

  @Test
  void refusesToCombineCurrencies() {
    assertThatThrownBy(() -> Money.of(1, "EUR").plus(Money.of(1, "USD")))
        .isInstanceOf(CurrencyMismatchException.class)
        .hasMessageContaining("EUR")
        .hasMessageContaining("USD");
    assertThatThrownBy(() -> Money.of(1, "EUR").minus(Money.of(1, "USD")))
        .isInstanceOf(CurrencyMismatchException.class);
  }

  @Test
  void takesTheNumberOfDecimalsFromTheCurrency() {
    assertThat(Money.of(5000, "USD")).hasToString("USD 50.00");
    assertThat(Money.of(5000, "JPY")).hasToString("JPY 5000");
    assertThat(Money.of(5000, "KWD")).hasToString("KWD 5.000");
    assertThat(Money.of(-5, "USD")).hasToString("USD -0.05");
  }

  @Test
  void knowsItsSign() {
    assertThat(Money.of(1, "EUR").isPositive()).isTrue();
    assertThat(Money.of(1, "EUR").isNegative()).isFalse();
    assertThat(Money.of(-1, "EUR").isNegative()).isTrue();
    assertThat(Money.of(-1, "EUR").isPositive()).isFalse();
    assertThat(Money.zero(EUR).isPositive()).isFalse();
    assertThat(Money.zero(EUR).isNegative()).isFalse();
  }

  @Test
  void rejectsCurrenciesWithoutMinorUnits() {
    assertThatThrownBy(() -> Money.of(1, "XAU"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("XAU");
    assertThatThrownBy(() -> new Money(1, null)).isInstanceOf(NullPointerException.class);
  }
}
