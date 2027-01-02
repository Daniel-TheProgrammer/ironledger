package dev.ironledger.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PostingTests {

  private final AccountId account = new AccountId(UUID.randomUUID());

  @Test
  void amountMustBePositive() {
    assertThatThrownBy(() -> Posting.debit(account, Money.of(0, "EUR")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Posting.credit(account, Money.of(-1, "EUR")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void reversingSwapsTheSideAndKeepsTheRest() {
    Posting debit = Posting.debit(account, Money.of(2000, "EUR"));

    assertThat(debit.reversed()).isEqualTo(Posting.credit(account, Money.of(2000, "EUR")));
    assertThat(debit.reversed().reversed()).isEqualTo(debit);
  }

  @Test
  void eachKindOfAccountGrowsOnItsNormalSide() {
    assertThat(AccountKind.ASSET.normalSide()).isEqualTo(Direction.DEBIT);
    assertThat(AccountKind.EXPENSE.normalSide()).isEqualTo(Direction.DEBIT);
    assertThat(AccountKind.LIABILITY.normalSide()).isEqualTo(Direction.CREDIT);
    assertThat(AccountKind.REVENUE.normalSide()).isEqualTo(Direction.CREDIT);
  }

  @Test
  void identifiersPrintAsTheirValue() {
    UUID value = UUID.randomUUID();

    assertThat(new AccountId(value)).hasToString(value.toString());
    assertThat(new JournalEntryId(value)).hasToString(value.toString());
  }
}
