package com.evinfraspace.CapitalTracker.portfolio;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;

/**
 * Builds valuation dates for history series and enforces range limits.
 */
public final class PortfolioHistoryDateGenerator {

	/** Inclusive day span limit for {@link HistoryInterval#DAY} (from..to). */
	public static final int MAX_DAY_SPAN_DAYS = 366;

	/** Inclusive month span limit for {@link HistoryInterval#MONTH}. */
	public static final int MAX_MONTH_SPAN_MONTHS = 120;

	private PortfolioHistoryDateGenerator() {
	}

	public static List<LocalDate> generate(LocalDate from, LocalDate to, HistoryInterval interval) {
		if (to.isBefore(from)) {
			throw DomainExceptions.badRequest(
					"INVALID_PERIOD",
					"Parameter 'to' must be on or after 'from'"
			);
		}
		return switch (interval) {
			case DAY -> generateDaily(from, to);
			case MONTH -> generateMonthly(from, to);
		};
	}

	private static List<LocalDate> generateDaily(LocalDate from, LocalDate to) {
		long days = ChronoUnit.DAYS.between(from, to) + 1;
		if (days > MAX_DAY_SPAN_DAYS) {
			throw DomainExceptions.badRequest(
					"HISTORY_RANGE_TOO_LARGE",
					"Daily history supports at most " + MAX_DAY_SPAN_DAYS
							+ " days; use MONTH interval or a shorter range"
			);
		}
		List<LocalDate> dates = new ArrayList<>((int) days);
		for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
			dates.add(date);
		}
		return dates;
	}

	private static List<LocalDate> generateMonthly(LocalDate from, LocalDate to) {
		long months = ChronoUnit.MONTHS.between(YearMonth.from(from), YearMonth.from(to)) + 1;
		if (months > MAX_MONTH_SPAN_MONTHS) {
			throw DomainExceptions.badRequest(
					"HISTORY_RANGE_TOO_LARGE",
					"Monthly history supports at most " + MAX_MONTH_SPAN_MONTHS + " months"
			);
		}
		List<LocalDate> dates = new ArrayList<>();
		dates.add(from);

		YearMonth yearMonth = YearMonth.from(from);
		LocalDate monthEnd = yearMonth.atEndOfMonth();
		if (!monthEnd.isAfter(from)) {
			yearMonth = yearMonth.plusMonths(1);
			monthEnd = yearMonth.atEndOfMonth();
		}
		while (monthEnd.isBefore(to)) {
			dates.add(monthEnd);
			yearMonth = yearMonth.plusMonths(1);
			monthEnd = yearMonth.atEndOfMonth();
		}

		if (!dates.getLast().equals(to)) {
			dates.add(to);
		}
		return dates;
	}
}
