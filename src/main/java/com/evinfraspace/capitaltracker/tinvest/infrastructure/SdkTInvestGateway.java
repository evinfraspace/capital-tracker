package com.evinfraspace.CapitalTracker.tinvest.infrastructure;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import com.evinfraspace.CapitalTracker.common.error.DomainException;
import com.evinfraspace.CapitalTracker.config.CapitalTrackerProperties;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.application.TInvestDiscoveryErrorClassifier;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestAccountData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestCandleData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestGateway;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestInstrumentData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestMoneyAmount;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationData;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestOperationsPage;
import com.evinfraspace.CapitalTracker.tinvest.domain.TInvestTradeData;
import com.evinfraspace.CapitalTracker.tinvest.infrastructure.TInvestDiagnosticPayloadBuilder.TInvestDiagnosticPayload;
import com.google.protobuf.Timestamp;

import ru.tinkoff.piapi.contract.v1.AccessLevel;
import ru.tinkoff.piapi.contract.v1.Account;
import ru.tinkoff.piapi.contract.v1.AccountStatus;
import ru.tinkoff.piapi.contract.v1.CandleInterval;
import ru.tinkoff.piapi.contract.v1.GetAccountsRequest;
import ru.tinkoff.piapi.contract.v1.GetAccountsResponse;
import ru.tinkoff.piapi.contract.v1.GetCandlesRequest;
import ru.tinkoff.piapi.contract.v1.GetCandlesResponse;
import ru.tinkoff.piapi.contract.v1.GetOperationsByCursorRequest;
import ru.tinkoff.piapi.contract.v1.GetOperationsByCursorResponse;
import ru.tinkoff.piapi.contract.v1.HistoricCandle;
import ru.tinkoff.piapi.contract.v1.Instrument;
import ru.tinkoff.piapi.contract.v1.InstrumentIdType;
import ru.tinkoff.piapi.contract.v1.InstrumentRequest;
import ru.tinkoff.piapi.contract.v1.InstrumentResponse;
import ru.tinkoff.piapi.contract.v1.InstrumentsServiceGrpc;
import ru.tinkoff.piapi.contract.v1.MarketDataServiceGrpc;
import ru.tinkoff.piapi.contract.v1.MoneyValue;
import ru.tinkoff.piapi.contract.v1.OperationItem;
import ru.tinkoff.piapi.contract.v1.OperationItemTrade;
import ru.tinkoff.piapi.contract.v1.OperationState;
import ru.tinkoff.piapi.contract.v1.OperationsServiceGrpc;
import ru.tinkoff.piapi.contract.v1.Quotation;
import ru.tinkoff.piapi.contract.v1.UsersServiceGrpc;
import ru.ttech.piapi.core.connector.ConnectorConfiguration;
import ru.ttech.piapi.core.connector.ServiceStubFactory;
import ru.ttech.piapi.core.connector.SyncStubWrapper;

/**
 * Official java-sdk-core gateway. SDK / protobuf types stay inside this class.
 * <p>
 * Period conversion: application passes half-open {@code [fromInclusive, toExclusive)}.
 * T-Invest {@code GetOperationsByCursor} treats {@code to} as inclusive, so this adapter
 * sends {@code to = toExclusive.minusNanos(1)} via {@link TInvestOperationsPeriodMapper}.
 */
public class SdkTInvestGateway implements TInvestGateway {

	private static final Logger log = LoggerFactory.getLogger(SdkTInvestGateway.class);
	private static final int MAX_ATTEMPTS = 3;

	private final SyncStubWrapper<UsersServiceGrpc.UsersServiceBlockingStub> users;
	private final SyncStubWrapper<OperationsServiceGrpc.OperationsServiceBlockingStub> operations;
	private final SyncStubWrapper<InstrumentsServiceGrpc.InstrumentsServiceBlockingStub> instruments;
	private final SyncStubWrapper<MarketDataServiceGrpc.MarketDataServiceBlockingStub> marketData;
	private final TInvestDiagnosticPayloadBuilder diagnosticPayloadBuilder;

	public SdkTInvestGateway(CapitalTrackerProperties.TInvestProperties properties) {
		Properties props = new Properties();
		props.setProperty("token", properties.getToken());
		props.setProperty("connection.timeout", String.valueOf(properties.getRequestTimeout().toMillis()));
		props.setProperty("connection.retry.max-attempts", "1");
		boolean sandbox = "SANDBOX".equalsIgnoreCase(properties.getEnvironment());
		props.setProperty("sandbox.enabled", Boolean.toString(sandbox));
		ConnectorConfiguration configuration = ConnectorConfiguration.loadFromProperties(props);
		ServiceStubFactory factory = ServiceStubFactory.create(configuration);
		this.users = factory.newSyncService(UsersServiceGrpc::newBlockingStub);
		this.operations = factory.newSyncService(OperationsServiceGrpc::newBlockingStub);
		this.instruments = factory.newSyncService(InstrumentsServiceGrpc::newBlockingStub);
		this.marketData = factory.newSyncService(MarketDataServiceGrpc::newBlockingStub);
		this.diagnosticPayloadBuilder = new TInvestDiagnosticPayloadBuilder(properties.getMaxRawPayloadLength());
	}

	@Override
	public List<TInvestAccountData> getAccounts() {
		GetAccountsResponse response = callWithRetry(
				() -> users.callSyncMethod(stub -> stub.getAccounts(GetAccountsRequest.getDefaultInstance()))
		);
		List<TInvestAccountData> result = new ArrayList<>();
		for (Account account : response.getAccountsList()) {
			AccessLevel access = account.getAccessLevel();
			AccountStatus status = account.getStatus();
			boolean apiAvailable = access != AccessLevel.ACCOUNT_ACCESS_LEVEL_NO_ACCESS
					&& status != AccountStatus.ACCOUNT_STATUS_CLOSED;
			result.add(new TInvestAccountData(
					account.getId(),
					blankToNull(account.getName()),
					account.getType().name(),
					status.name(),
					toInstant(account.hasOpenedDate() ? account.getOpenedDate() : null),
					toInstant(account.hasClosedDate() ? account.getClosedDate() : null),
					apiAvailable,
					access.name()
			));
		}
		return List.copyOf(result);
	}

	@Override
	public TInvestOperationsPage getOperations(
			String externalAccountId,
			Instant fromInclusive,
			Instant toExclusive,
			String cursor,
			int limit
	) {
		int pageLimit = Math.min(Math.max(limit, 1), API_MAX_PAGE_LIMIT);
		GetOperationsByCursorRequest.Builder builder = GetOperationsByCursorRequest.newBuilder()
				.setAccountId(externalAccountId)
				.setLimit(pageLimit)
				.setState(OperationState.OPERATION_STATE_EXECUTED)
				.setWithoutCommissions(false)
				.setWithoutTrades(false);
		if (fromInclusive != null) {
			builder.setFrom(TInvestOperationsPeriodMapper.toTimestamp(fromInclusive));
		}
		if (toExclusive != null) {
			Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
			builder.setTo(TInvestOperationsPeriodMapper.toTimestamp(toInclusive));
		}
		if (cursor != null && !cursor.isBlank()) {
			builder.setCursor(cursor);
		}
		GetOperationsByCursorResponse response = callWithRetry(
				() -> operations.callSyncMethod(stub -> stub.getOperationsByCursor(builder.build()))
		);
		List<TInvestOperationData> items = new ArrayList<>();
		for (OperationItem item : response.getItemsList()) {
			items.add(mapOperation(item));
		}
		String nextCursor = blankToNull(response.getNextCursor());
		return new TInvestOperationsPage(response.getHasNext(), nextCursor, List.copyOf(items));
	}

	@Override
	public TInvestInstrumentData getInstrument(String instrumentUid) {
		if (instrumentUid == null || instrumentUid.isBlank()) {
			throw new DomainException(
					TInvestErrorCodes.INSTRUMENT_UID_MISSING,
					"Instrument UID is missing",
					HttpStatus.BAD_REQUEST.value()
			);
		}
		InstrumentRequest request = InstrumentRequest.newBuilder()
				.setIdType(InstrumentIdType.INSTRUMENT_ID_TYPE_UID)
				.setId(instrumentUid)
				.build();
		try {
			InstrumentResponse response = callWithRetry(
					() -> instruments.callSyncMethod(stub -> stub.getInstrumentBy(request))
			);
			if (!response.hasInstrument()) {
				throw new DomainException(
						TInvestErrorCodes.INSTRUMENT_RESPONSE_INVALID,
						"Instrument response without instrument body",
						HttpStatus.BAD_GATEWAY.value()
				);
			}
			Instrument instrument = response.getInstrument();
			return new TInvestInstrumentData(
					blankToNull(instrument.getUid()),
					blankToNull(instrument.getPositionUid()),
					blankToNull(instrument.getFigi()),
					blankToNull(instrument.getTicker()),
					blankToNull(instrument.getClassCode()),
					blankToNull(instrument.getName()),
					blankToNull(instrument.getInstrumentType()),
					blankToNull(instrument.getCurrency()),
					instrument.getLot(),
					instrument.getApiTradeAvailableFlag(),
					instrument.getTradingStatus().name()
			);
		}
		catch (DomainException ex) {
			if (TInvestDiscoveryErrorClassifier.isLocalInstrumentError(ex.getCode())) {
				throw ex;
			}
			if (TInvestDiscoveryErrorClassifier.isFatalForDiscovery(ex)) {
				// Auth / rate-limit / timeout / unavailable must fail the whole discovery run.
				throw ex;
			}
			if (TInvestErrorCodes.T_INVEST_ACCOUNT_NOT_FOUND.equals(ex.getCode())) {
				throw new DomainException(
						TInvestErrorCodes.INSTRUMENT_NOT_FOUND,
						"Instrument not found: " + instrumentUid,
						HttpStatus.NOT_FOUND.value()
				);
			}
			if (TInvestErrorCodes.T_INVEST_INVALID_RESPONSE.equals(ex.getCode())) {
				throw new DomainException(
						TInvestErrorCodes.INSTRUMENT_RESPONSE_INVALID,
						"Invalid instrument response for: " + instrumentUid,
						HttpStatus.BAD_GATEWAY.value()
				);
			}
			throw new DomainException(
					TInvestErrorCodes.INSTRUMENT_FETCH_FAILED,
					"Failed to fetch instrument: " + instrumentUid,
					HttpStatus.BAD_GATEWAY.value()
			);
		}
	}

	@Override
	public List<TInvestCandleData> getDailyCandles(
			String instrumentUid,
			Instant fromInclusive,
			Instant toExclusive
	) {
		if (instrumentUid == null || instrumentUid.isBlank()) {
			throw new DomainException(
					TInvestErrorCodes.INSTRUMENT_UID_MISSING,
					"Instrument UID is missing",
					HttpStatus.BAD_REQUEST.value()
			);
		}
		if (fromInclusive == null || toExclusive == null || !toExclusive.isAfter(fromInclusive)) {
			throw new DomainException(
					TInvestErrorCodes.T_INVEST_INVALID_RESPONSE,
					"Candle period must satisfy from < to",
					HttpStatus.BAD_REQUEST.value()
			);
		}
		GetCandlesRequest.Builder builder = GetCandlesRequest.newBuilder()
				.setInstrumentId(instrumentUid.trim())
				.setInterval(CandleInterval.CANDLE_INTERVAL_DAY)
				.setFrom(TInvestOperationsPeriodMapper.toTimestamp(fromInclusive));
		Instant toInclusive = TInvestOperationsPeriodMapper.toInclusiveUpperBound(toExclusive);
		builder.setTo(TInvestOperationsPeriodMapper.toTimestamp(toInclusive));

		GetCandlesResponse response = callWithRetry(
				() -> marketData.callSyncMethod(stub -> stub.getCandles(builder.build()))
		);
		List<TInvestCandleData> result = new ArrayList<>();
		for (HistoricCandle candle : response.getCandlesList()) {
			if (!candle.hasClose() || !candle.hasTime()) {
				continue;
			}
			Quotation close = candle.getClose();
			result.add(new TInvestCandleData(
					toInstant(candle.getTime()),
					TInvestMoneyMapper.toBigDecimal(close.getUnits(), close.getNano()),
					candle.getIsComplete()
			));
		}
		return List.copyOf(result);
	}

	private TInvestOperationData mapOperation(OperationItem item) {
		List<TInvestTradeData> trades = new ArrayList<>();
		if (item.hasTradesInfo()) {
			for (OperationItemTrade trade : item.getTradesInfo().getTradesList()) {
				trades.add(new TInvestTradeData(
						blankToNull(trade.getNum()),
						toInstant(trade.hasDate() ? trade.getDate() : null),
						BigDecimal.valueOf(trade.getQuantity()),
						mapMoney(trade.hasPrice() ? trade.getPrice() : null)
				));
			}
		}
		TInvestMoneyAmount payment = mapMoney(item.hasPayment() ? item.getPayment() : null);
		TInvestMoneyAmount price = mapMoney(item.hasPrice() ? item.getPrice() : null);
		TInvestMoneyAmount commission = mapMoney(item.hasCommission() ? item.getCommission() : null);
		TInvestMoneyAmount accrued = mapMoney(item.hasAccruedInt() ? item.getAccruedInt() : null);
		TInvestDiagnosticPayloadBuilder.DiagnosticJson diagnostic = diagnosticPayloadBuilder.build(
				new TInvestDiagnosticPayload(
						blankToNull(item.getId()),
						blankToNull(item.getParentOperationId()),
						item.getType().name(),
						item.getType().getNumber() == 0 && item.getType().name().equals("UNRECOGNIZED")
								? null
								: item.getType().getNumber(),
						item.getState().name(),
						blankToNull(item.getName()),
						item.hasDate() ? toInstant(item.getDate()).toString() : null,
						blankToNull(item.getInstrumentUid()),
						blankToNull(item.getPositionUid()),
						blankToNull(item.getFigi()),
						blankToNull(item.getTicker()),
						blankToNull(item.getClassCode()),
						moneyProto(item.hasPayment() ? item.getPayment() : null),
						moneyProto(item.hasPrice() ? item.getPrice() : null),
						moneyProto(item.hasCommission() ? item.getCommission() : null),
						TInvestDiagnosticPayload.accruedMap(accrued),
						item.getQuantity(),
						item.getQuantityDone(),
						List.copyOf(trades),
						item.getChildOperationsCount()
				)
		);
		return new TInvestOperationData(
				blankToNull(item.getCursor()),
				blankToNull(item.getId()),
				blankToNull(item.getParentOperationId()),
				item.getType().name(),
				item.getType().getNumber() == 0 && item.getType().name().equals("UNRECOGNIZED")
						? null
						: item.getType().getNumber(),
				item.getState().name(),
				blankToNull(item.getName()),
				toInstant(item.hasDate() ? item.getDate() : null),
				blankToNull(item.getInstrumentUid()),
				blankToNull(item.getPositionUid()),
				blankToNull(item.getFigi()),
				blankToNull(item.getTicker()),
				blankToNull(item.getClassCode()),
				payment,
				price,
				commission,
				accrued,
				BigDecimal.valueOf(item.getQuantity()),
				BigDecimal.valueOf(item.getQuantityDone()),
				List.copyOf(trades),
				item.getChildOperationsCount(),
				diagnostic.json(),
				diagnostic.truncated()
		);
	}

	private static Map<String, Object> moneyProto(MoneyValue money) {
		if (money == null) {
			return null;
		}
		return TInvestDiagnosticPayload.protoMoneyMap(money.getUnits(), money.getNano(), money.getCurrency());
	}

	private static TInvestMoneyAmount mapMoney(MoneyValue money) {
		if (money == null) {
			return null;
		}
		return TInvestMoneyMapper.toMoneyAmount(money.getUnits(), money.getNano(), money.getCurrency());
	}

	private <T> T callWithRetry(ApiCall<T> call) {
		int attempt = 0;
		Throwable last = null;
		while (attempt < MAX_ATTEMPTS) {
			attempt++;
			try {
				return call.execute();
			}
			catch (RuntimeException ex) {
				last = ex;
				if (attempt >= MAX_ATTEMPTS || !TInvestErrorMapper.isRetryable(ex)) {
					log.warn("T-Invest API call failed: {}", TInvestErrorMapper.map(ex).getCode());
					throw TInvestErrorMapper.map(ex);
				}
				try {
					TimeUnit.MILLISECONDS.sleep(200L * attempt);
				}
				catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					throw TInvestErrorMapper.map(ex);
				}
			}
		}
		throw TInvestErrorMapper.map(last == null ? new IllegalStateException("T-Invest call failed") : last);
	}

	private static Instant toInstant(Timestamp timestamp) {
		return TInvestOperationsPeriodMapper.fromTimestamp(timestamp);
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	@FunctionalInterface
	private interface ApiCall<T> {
		T execute();
	}
}
