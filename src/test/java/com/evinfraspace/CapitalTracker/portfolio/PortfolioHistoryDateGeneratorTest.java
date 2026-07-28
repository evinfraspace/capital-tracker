package com.evinfraspace.CapitalTracker.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.evinfraspace.CapitalTracker.common.error.DomainException;

class PortfolioHistoryDateGeneratorTest {

	@Test
	void dailyGeneratesInclusiveRange() {
		List<LocalDate> dates = PortfolioHistoryDateGenerator.generate(
				LocalDate.of(2024, 1, 1),
				LocalDate.of(2024, 1, 3),
				HistoryInterval.DAY
		);
		assertThat(dates).containsExactly(
				LocalDate.of(2024, 1, 1),
				LocalDate.of(2024, 1, 2),
				LocalDate.of(2024, 1, 3)
		);
	}

	@Test
	void monthlyIncludesFromMonthEndsAndTo() {
		List<LocalDate> dates = PortfolioHistoryDateGenerator.generate(
				LocalDate.of(2024, 1, 10),
				LocalDate.of(2024, 3, 15),
				HistoryInterval.MONTH
		);
		assertThat(dates).containsExactly(
				LocalDate.of(2024, 1, 10),
				LocalDate.of(2024, 1, 31),
				LocalDate.of(2024, 2, 29),
				LocalDate.of(2024, 3, 15)
		);
	}

	@Test
	void rejectsInvalidPeriod() {
		assertThatThrownBy(() -> PortfolioHistoryDateGenerator.generate(
				LocalDate.of(2024, 2, 1),
				LocalDate.of(2024, 1, 1),
				HistoryInterval.DAY
		))
				.isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo("INVALID_PERIOD");
	}

	@Test
	void rejectsOversizedDailyRange() {
		assertThatThrownBy(() -> PortfolioHistoryDateGenerator.generate(
				LocalDate.of(2020, 1, 1),
				LocalDate.of(2022, 1, 1),
				HistoryInterval.DAY
		))
				.isInstanceOf(DomainException.class)
				.extracting(ex -> ((DomainException) ex).getCode())
				.isEqualTo("HISTORY_RANGE_TOO_LARGE");
	}
}
