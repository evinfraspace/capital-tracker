package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class TInvestMoneyMapperTest {

	@Test
	void positiveUnitsAndNano() {
		assertThat(TInvestMoneyMapper.toBigDecimal(12, 345_000_000))
				.isEqualByComparingTo("12.345");
	}

	@Test
	void negativeUnitsAndNano() {
		assertThat(TInvestMoneyMapper.toBigDecimal(-3, -250_000_000))
				.isEqualByComparingTo("-3.25");
	}

	@Test
	void valueLessThanOne() {
		assertThat(TInvestMoneyMapper.toBigDecimal(0, 1))
				.isEqualByComparingTo("0.000000001");
	}

	@Test
	void largeValue() {
		assertThat(TInvestMoneyMapper.toBigDecimal(9_000_000_000L, 999_999_999))
				.isEqualByComparingTo("9000000000.999999999");
	}

	@Test
	void noPrecisionLoss() {
		BigDecimal value = TInvestMoneyMapper.toBigDecimal(1, 123_456_789);
		assertThat(value.toPlainString()).isEqualTo("1.123456789");
	}

	@Test
	void moneyAmountKeepsCurrency() {
		assertThat(TInvestMoneyMapper.toMoneyAmount(1, 0, "rub").currency()).isEqualTo("rub");
		assertThat(TInvestMoneyMapper.toMoneyAmount(1, 0, "rub").value()).isEqualByComparingTo("1");
	}
}
