package com.evinfraspace.CapitalTracker.tinvest.support;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestCandleData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationsPage;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;

/**
 * In-memory fake gateway for tests. Never calls the real T-Invest API.
 */
public class FakeTInvestGateway implements TInvestGateway {

	private final List<TInvestAccountData> accounts = new ArrayList<>();
	private final Map<String, TInvestInstrumentData> instruments = new LinkedHashMap<>();
	private final Map<String, List<TInvestOperationData>> operationsByAccount = new LinkedHashMap<>();
	private final Map<String, List<TInvestCandleData>> candlesByInstrument = new LinkedHashMap<>();
	private final AtomicInteger instrumentFetchCount = new AtomicInteger();
	private final AtomicInteger operationsFetchCount = new AtomicInteger();
	private final AtomicInteger accountsFetchCount = new AtomicInteger();
	private final AtomicInteger candlesFetchCount = new AtomicInteger();
	private final AtomicBoolean sawActiveTransactionDuringApiCall = new AtomicBoolean(false);
	private final Map<String, RuntimeException> instrumentErrors = new LinkedHashMap<>();
	private final Map<String, RuntimeException> candleErrors = new LinkedHashMap<>();
	private RuntimeException operationsError;
	private int forcedPageLimit = TInvestGateway.API_MAX_PAGE_LIMIT;
	private String repeatingCursor;
	private Instant lastFromInclusive;
	private Instant lastToExclusive;

	public FakeTInvestGateway clear() {
		accounts.clear();
		instruments.clear();
		operationsByAccount.clear();
		candlesByInstrument.clear();
		instrumentErrors.clear();
		candleErrors.clear();
		operationsError = null;
		instrumentFetchCount.set(0);
		operationsFetchCount.set(0);
		accountsFetchCount.set(0);
		candlesFetchCount.set(0);
		sawActiveTransactionDuringApiCall.set(false);
		forcedPageLimit = TInvestGateway.API_MAX_PAGE_LIMIT;
		repeatingCursor = null;
		lastFromInclusive = null;
		lastToExclusive = null;
		return this;
	}

	public FakeTInvestGateway addAccount(TInvestAccountData account) {
		accounts.add(account);
		return this;
	}

	public FakeTInvestGateway addInstrument(TInvestInstrumentData instrument) {
		instruments.put(instrument.instrumentUid(), instrument);
		return this;
	}

	public FakeTInvestGateway instrumentError(String uid, RuntimeException error) {
		instrumentErrors.put(uid, error);
		return this;
	}

	public FakeTInvestGateway operationsError(RuntimeException error) {
		this.operationsError = error;
		return this;
	}

	public FakeTInvestGateway setOperations(String accountId, List<TInvestOperationData> operations) {
		operationsByAccount.put(accountId, List.copyOf(operations));
		return this;
	}

	public FakeTInvestGateway setCandles(String instrumentUid, List<TInvestCandleData> candles) {
		candlesByInstrument.put(instrumentUid, List.copyOf(candles));
		return this;
	}

	public FakeTInvestGateway candleError(String instrumentUid, RuntimeException error) {
		candleErrors.put(instrumentUid, error);
		return this;
	}

	public FakeTInvestGateway setForcedPageLimit(int forcedPageLimit) {
		this.forcedPageLimit = forcedPageLimit;
		return this;
	}

	public FakeTInvestGateway setRepeatingCursor(String repeatingCursor) {
		this.repeatingCursor = repeatingCursor;
		return this;
	}

	public int instrumentFetchCount() {
		return instrumentFetchCount.get();
	}

	public int operationsFetchCount() {
		return operationsFetchCount.get();
	}

	public int candlesFetchCount() {
		return candlesFetchCount.get();
	}

	public boolean sawActiveTransactionDuringApiCall() {
		return sawActiveTransactionDuringApiCall.get();
	}

	public Instant lastFromInclusive() {
		return lastFromInclusive;
	}

	public Instant lastToExclusive() {
		return lastToExclusive;
	}

	private <T> T track(Supplier<T> call) {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			sawActiveTransactionDuringApiCall.set(true);
		}
		return call.get();
	}

	@Override
	public List<TInvestAccountData> getAccounts() {
		return track(() -> {
			accountsFetchCount.incrementAndGet();
			return List.copyOf(accounts);
		});
	}

	@Override
	public TInvestOperationsPage getOperations(
			String externalAccountId,
			Instant from,
			Instant to,
			String cursor,
			int limit
	) {
		return track(() -> {
			operationsFetchCount.incrementAndGet();
			lastFromInclusive = from;
			lastToExclusive = to;
			if (operationsError != null) {
				throw operationsError;
			}
			if (limit > TInvestGateway.API_MAX_PAGE_LIMIT) {
				throw new IllegalArgumentException("limit exceeds API maximum");
			}
			int pageSize = Math.min(limit, forcedPageLimit);
			List<TInvestOperationData> all = operationsByAccount.getOrDefault(externalAccountId, List.of());
			int start = 0;
			if (cursor != null && !cursor.isBlank()) {
				start = Integer.parseInt(cursor);
			}
			int end = Math.min(start + pageSize, all.size());
			List<TInvestOperationData> slice = all.subList(start, end);
			boolean hasNext = end < all.size();
			String nextCursor;
			if (repeatingCursor != null && hasNext) {
				nextCursor = repeatingCursor;
			}
			else {
				nextCursor = hasNext ? Integer.toString(end) : null;
			}
			return new TInvestOperationsPage(hasNext, nextCursor, List.copyOf(slice));
		});
	}

	@Override
	public TInvestInstrumentData getInstrument(String instrumentUid) {
		return track(() -> {
			instrumentFetchCount.incrementAndGet();
			if (instrumentErrors.containsKey(instrumentUid)) {
				throw instrumentErrors.get(instrumentUid);
			}
			TInvestInstrumentData data = instruments.get(instrumentUid);
			if (data == null) {
				throw new IllegalArgumentException("unknown instrument");
			}
			return data;
		});
	}

	@Override
	public List<TInvestCandleData> getDailyCandles(
			String instrumentUid,
			Instant fromInclusive,
			Instant toExclusive
	) {
		return track(() -> {
			candlesFetchCount.incrementAndGet();
			lastFromInclusive = fromInclusive;
			lastToExclusive = toExclusive;
			if (candleErrors.containsKey(instrumentUid)) {
				throw candleErrors.get(instrumentUid);
			}
			List<TInvestCandleData> all = candlesByInstrument.getOrDefault(instrumentUid, List.of());
			return all.stream()
					.filter(c -> c.time() != null
							&& !c.time().isBefore(fromInclusive)
							&& c.time().isBefore(toExclusive))
					.toList();
		});
	}

	public static TInvestOperationData op(
			String id,
			String type,
			Instant at,
			String instrumentUid,
			TInvestMoneyAmount payment,
			BigDecimal quantity,
			List<TInvestTradeData> trades
	) {
		return new TInvestOperationData(
				null,
				id,
				null,
				type,
				null,
				"OPERATION_STATE_EXECUTED",
				null,
				at,
				instrumentUid,
				null,
				null,
				null,
				null,
				payment,
				null,
				null,
				null,
				quantity,
				quantity,
				trades == null ? List.of() : trades,
				0,
				"{\"id\":\"" + id + "\"}",
				false
		);
	}

	public static TInvestOperationData opFull(
			String id,
			String type,
			Instant at,
			String instrumentUid,
			TInvestMoneyAmount payment,
			TInvestMoneyAmount price,
			TInvestMoneyAmount commission,
			TInvestMoneyAmount accruedInterest,
			BigDecimal quantity,
			BigDecimal quantityDone,
			List<TInvestTradeData> trades,
			int childOperationsCount,
			String description
	) {
		return new TInvestOperationData(
				null,
				id,
				null,
				type,
				null,
				"OPERATION_STATE_EXECUTED",
				description,
				at,
				instrumentUid,
				null,
				null,
				null,
				null,
				payment,
				price,
				commission,
				accruedInterest,
				quantity,
				quantityDone,
				trades == null ? List.of() : trades,
				childOperationsCount,
				"{\"id\":\"" + id + "\"}",
				false
		);
	}
}
