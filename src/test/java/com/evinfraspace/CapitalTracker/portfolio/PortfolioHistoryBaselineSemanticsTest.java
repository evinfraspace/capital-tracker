package com.evinfraspace.CapitalTracker.portfolio;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.common.MoneyMath;
import com.evinfraspace.CapitalTracker.marketprice.MarketPrice;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioHistoryPoint;

/**
 * Pure unit coverage of periodBaseline semantics used by history points.
 */
class PortfolioHistoryBaselineSemanticsTest {

	@Test
	void firstPointBaselineEqualsStartValueAndResultIsZero() {
		BigDecimal start = money("100000.00");
		PortfolioHistoryPoint point = PortfolioHistoryPoint.of(
				LocalDate.of(2024, 1, 10),
				start,
				start,
				money("0.00"),
				money("0.00")
		);
		assertThat(point.totalValue()).isEqualByComparingTo(start);
		assertThat(point.periodBaseline()).isEqualByComparingTo(start);
		assertThat(point.cumulativeInvestmentResult()).isEqualByComparingTo("0.00");
		assertThat(point.cumulativeNetExternalFlow()).isEqualByComparingTo("0.00");
		assertThat(point.cumulativeNetExternalInvested()).isEqualByComparingTo(point.cumulativeNetExternalFlow());
	}

	@Test
	void depositAfterStartIncreasesBaseline() {
		BigDecimal start = money("100000.00");
		BigDecimal netFlow = money("5000.00");
		BigDecimal baseline = MoneyMath.money(start.add(netFlow));
		BigDecimal total = money("106000.00");
		PortfolioHistoryPoint point = PortfolioHistoryPoint.of(
				LocalDate.of(2024, 1, 20),
				total,
				baseline,
				netFlow,
				MoneyMath.money(total.subtract(baseline))
		);
		assertThat(point.periodBaseline()).isEqualByComparingTo("105000.00");
		assertThat(point.cumulativeInvestmentResult()).isEqualByComparingTo("1000.00");
	}

	@Test
	void withdrawalAfterStartDecreasesBaseline() {
		BigDecimal start = money("100000.00");
		BigDecimal netFlow = money("-2000.00");
		BigDecimal baseline = MoneyMath.money(start.add(netFlow));
		BigDecimal total = money("99000.00");
		PortfolioHistoryPoint point = PortfolioHistoryPoint.of(
				LocalDate.of(2024, 1, 20),
				total,
				baseline,
				netFlow,
				MoneyMath.money(total.subtract(baseline))
		);
		assertThat(point.periodBaseline()).isEqualByComparingTo("98000.00");
		assertThat(point.cumulativeInvestmentResult()).isEqualByComparingTo("1000.00");
	}

	@Test
	void priceChangeAffectsTotalNotBaseline() {
		BigDecimal start = money("100000.00");
		BigDecimal baseline = start;
		BigDecimal total = money("101000.00");
		PortfolioHistoryPoint point = PortfolioHistoryPoint.of(
				LocalDate.of(2024, 1, 15),
				total,
				baseline,
				money("0.00"),
				MoneyMath.money(total.subtract(baseline))
		);
		assertThat(point.periodBaseline()).isEqualByComparingTo(start);
		assertThat(point.totalValue()).isEqualByComparingTo("101000.00");
		assertThat(point.cumulativeInvestmentResult()).isEqualByComparingTo("1000.00");
	}

	@Test
	void investmentResultEqualsTotalMinusBaselineIncludingNegative() {
		BigDecimal baseline = money("100000.00");
		BigDecimal total = money("95000.00");
		PortfolioHistoryPoint point = PortfolioHistoryPoint.of(
				LocalDate.of(2024, 2, 1),
				total,
				baseline,
				money("0.00"),
				MoneyMath.money(total.subtract(baseline))
		);
		assertThat(point.cumulativeInvestmentResult()).isEqualByComparingTo("-5000.00");
		assertThat(point.totalValue().subtract(point.periodBaseline()))
				.isEqualByComparingTo(point.cumulativeInvestmentResult());
	}

	@Test
	void marketPriceLookupPicksLatestOnOrBefore() {
		UUID instrumentId = UUID.randomUUID();
		MarketPrice earlier = price(instrumentId, "2024-01-10", "1000");
		MarketPrice later = price(instrumentId, "2024-01-15", "1100");
		MarketPriceLookup lookup = MarketPriceLookup.from(List.of(earlier, later));
		assertThat(lookup.requireLatestOnOrBefore(instrumentId, LocalDate.of(2024, 1, 12)).getPrice())
				.isEqualByComparingTo("1000");
		assertThat(lookup.requireLatestOnOrBefore(instrumentId, LocalDate.of(2024, 1, 15)).getPrice())
				.isEqualByComparingTo("1100");
	}

	private static BigDecimal money(String value) {
		return MoneyMath.money(new BigDecimal(value));
	}

	private static MarketPrice price(UUID instrumentId, String date, String value) {
		return new MarketPrice(
				UUID.randomUUID(),
				instrumentId,
				LocalDate.parse(date),
				new BigDecimal(value),
				CurrencyCode.RUB,
				"MANUAL"
		);
	}
}
