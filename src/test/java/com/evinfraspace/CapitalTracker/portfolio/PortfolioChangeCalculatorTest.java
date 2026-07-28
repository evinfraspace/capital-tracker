package com.evinfraspace.CapitalTracker.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.CurrencyCode;
import com.evinfraspace.CapitalTracker.operation.OperationSource;
import com.evinfraspace.CapitalTracker.operation.OperationType;
import com.evinfraspace.CapitalTracker.operation.PortfolioOperation;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioChangeResponse;
import com.evinfraspace.CapitalTracker.portfolio.dto.PortfolioValueResponse;

class PortfolioChangeCalculatorTest {

	private final PortfolioChangeCalculator calculator = new PortfolioChangeCalculator();
	private final UUID accountId = UUID.randomUUID();

	@Test
	void investmentResultSeparatesExternalFlowsFromMarketGain() {
		PortfolioValueResponse start = value("0.00");
		PortfolioValueResponse end = value("101000.00");
		List<PortfolioOperation> period = List.of(
				op(OperationType.DEPOSIT, "100000.00", "0", "2024-01-10T10:00:00Z")
		);

		PortfolioChangeResponse change = calculator.calculate(start, end, period);

		assertEquals(new BigDecimal("100000.00"), change.deposits());
		assertEquals(new BigDecimal("0.00"), change.withdrawals());
		assertEquals(new BigDecimal("100000.00"), change.netExternalCashFlow());
		assertEquals(new BigDecimal("1000.00"), change.investmentResult());
		assertEquals(new BigDecimal("1000.00"), change.residualMarketAndTradingResult());
	}

	@Test
	void residualIsolatesMarketResultAfterDividendFeeTaxAndWithdrawal() {
		PortfolioValueResponse start = value("100000.00");
		// end: after +dividend 500, -fee 50, -tax 100, -withdrawal 1000, +market 2000
		// investmentResult = end - start - deposits + withdrawals
		// Assume end = 100000 + 500 - 50 - 100 - 1000 + 2000 = 101350
		PortfolioValueResponse end = value("101350.00");
		List<PortfolioOperation> period = List.of(
				op(OperationType.DIVIDEND, "500.00", "0", "2024-02-01T10:00:00Z"),
				op(OperationType.FEE, "50.00", "0", "2024-02-02T10:00:00Z"),
				op(OperationType.TAX, "100.00", "0", "2024-02-03T10:00:00Z"),
				op(OperationType.WITHDRAWAL, "1000.00", "0", "2024-02-04T10:00:00Z")
		);

		PortfolioChangeResponse change = calculator.calculate(start, end, period);

		assertEquals(new BigDecimal("0.00"), change.deposits());
		assertEquals(new BigDecimal("1000.00"), change.withdrawals());
		assertEquals(new BigDecimal("-1000.00"), change.netExternalCashFlow());
		// 101350 - 100000 - 0 + 1000 = 2350
		assertEquals(new BigDecimal("2350.00"), change.investmentResult());
		assertEquals(new BigDecimal("500.00"), change.dividends());
		assertEquals(new BigDecimal("50.00"), change.fees());
		assertEquals(new BigDecimal("100.00"), change.taxes());
		// residual = 2350 - 500 - 0 + 50 + 100 = 2000
		assertEquals(new BigDecimal("2000.00"), change.residualMarketAndTradingResult());
	}

	@Test
	void usesBigDecimalWithoutDouble() {
		PortfolioValueResponse start = value("0.10");
		PortfolioValueResponse end = value("0.30");
		PortfolioChangeResponse change = calculator.calculate(start, end, List.of());
		assertEquals(new BigDecimal("0.20"), change.investmentResult());
	}

	private PortfolioValueResponse value(String total) {
		return new PortfolioValueResponse(
				accountId,
				LocalDate.of(2024, 1, 1),
				CurrencyCode.RUB,
				new BigDecimal(total),
				new BigDecimal("0.00"),
				new BigDecimal(total),
				List.of()
		);
	}

	private PortfolioOperation op(OperationType type, String amount, String fee, String at) {
		return new PortfolioOperation(
				UUID.randomUUID(),
				accountId,
				null,
				Instant.parse(at),
				type,
				null,
				null,
				new BigDecimal(amount),
				new BigDecimal(fee),
				CurrencyCode.RUB,
				null,
				OperationSource.MANUAL,
				Instant.parse(at)
		);
	}
}
