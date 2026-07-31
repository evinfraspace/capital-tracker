package com.evinfraspace.CapitalTracker.tinvest.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.Instrument;
import com.evinfraspace.CapitalTracker.instrument.InstrumentService;
import com.evinfraspace.CapitalTracker.tinvest.TInvestErrorCodes;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalBrokerSource;
import com.evinfraspace.CapitalTracker.tinvest.domain.ExternalIdentifierType;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentExternalIdentifier;
import com.evinfraspace.CapitalTracker.tinvest.domain.InstrumentExternalIdentifierRepository;
import com.evinfraspace.CapitalTracker.tinvest.dto.InstrumentLinkReclassifyResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.InstrumentLinkResponse;
import com.evinfraspace.CapitalTracker.tinvest.dto.LinkInstrumentRequest;

@Service
public class TInvestInstrumentLinkService {

	private final InstrumentExternalIdentifierRepository identifierRepository;
	private final InstrumentService instrumentService;
	private final TInvestDiscoveryService discoveryService;

	public TInvestInstrumentLinkService(
			InstrumentExternalIdentifierRepository identifierRepository,
			InstrumentService instrumentService,
			@org.springframework.context.annotation.Lazy TInvestDiscoveryService discoveryService
	) {
		this.identifierRepository = identifierRepository;
		this.instrumentService = instrumentService;
		this.discoveryService = discoveryService;
	}

	@Transactional(readOnly = true)
	public Optional<UUID> findLinkedInstrumentId(String instrumentUid) {
		if (instrumentUid == null || instrumentUid.isBlank()) {
			return Optional.empty();
		}
		return identifierRepository.findBySourceAndIdentifierTypeAndIdentifierValue(
						ExternalBrokerSource.T_INVESTMENTS,
						ExternalIdentifierType.INSTRUMENT_UID,
						instrumentUid.trim()
				)
				.map(InstrumentExternalIdentifier::getInstrumentId);
	}

	@Transactional(readOnly = true)
	public Map<String, UUID> findLinkedInstrumentIds(Collection<String> instrumentUids) {
		Map<String, UUID> result = new HashMap<>();
		if (instrumentUids == null || instrumentUids.isEmpty()) {
			return result;
		}
		List<String> values = instrumentUids.stream()
				.filter(uid -> uid != null && !uid.isBlank())
				.map(String::trim)
				.distinct()
				.toList();
		if (values.isEmpty()) {
			return result;
		}
		identifierRepository.findBySourceAndIdentifierTypeAndIdentifierValueIn(
						ExternalBrokerSource.T_INVESTMENTS,
						ExternalIdentifierType.INSTRUMENT_UID,
						values
				)
				.forEach(id -> result.put(id.getIdentifierValue(), id.getInstrumentId()));
		return result;
	}

	@Transactional(readOnly = true)
	public Map<String, UUID> findAllLinkedInstrumentUids() {
		Map<String, UUID> result = new HashMap<>();
		identifierRepository.findBySourceAndIdentifierType(
						ExternalBrokerSource.T_INVESTMENTS,
						ExternalIdentifierType.INSTRUMENT_UID
				)
				.forEach(id -> result.put(id.getIdentifierValue(), id.getInstrumentId()));
		return result;
	}

	@Transactional
	public InstrumentLinkResponse link(LinkInstrumentRequest request) {
		return linkAndReclassify(request).link();
	}

	@Transactional
	public LinkWithReclassify linkAndReclassify(LinkInstrumentRequest request) {
		Instrument instrument = instrumentService.requireInstrument(request.instrumentId());
		String uid = request.instrumentUid().trim();

		Optional<InstrumentExternalIdentifier> existingUid = identifierRepository
				.findBySourceAndIdentifierTypeAndIdentifierValue(
						ExternalBrokerSource.T_INVESTMENTS,
						ExternalIdentifierType.INSTRUMENT_UID,
						uid
				);

		boolean createdNew = existingUid.isEmpty();
		List<InstrumentExternalIdentifier> saved = new ArrayList<>();
		try {
			saved.add(findOrCreate(instrument.getId(), ExternalIdentifierType.INSTRUMENT_UID, uid));
			if (notBlank(request.figi())) {
				saved.add(findOrCreate(instrument.getId(), ExternalIdentifierType.FIGI, request.figi().trim()));
			}
			if (notBlank(request.positionUid())) {
				saved.add(findOrCreate(
						instrument.getId(),
						ExternalIdentifierType.POSITION_UID,
						request.positionUid().trim()
				));
			}
			if (notBlank(request.ticker()) && notBlank(request.classCode())) {
				saved.add(findOrCreate(
						instrument.getId(),
						ExternalIdentifierType.TICKER_CLASS_CODE,
						request.ticker().trim().toUpperCase() + "_" + request.classCode().trim()
				));
			}
		}
		catch (DataIntegrityViolationException ex) {
			throw DomainExceptions.conflict(
					TInvestErrorCodes.T_INVEST_INSTRUMENT_LINK_EXISTS,
					"External instrument identifier already linked"
			);
		}

		String figi = saved.stream()
				.filter(id -> id.getIdentifierType() == ExternalIdentifierType.FIGI)
				.map(InstrumentExternalIdentifier::getIdentifierValue)
				.findFirst()
				.orElse(null);
		String positionUid = saved.stream()
				.filter(id -> id.getIdentifierType() == ExternalIdentifierType.POSITION_UID)
				.map(InstrumentExternalIdentifier::getIdentifierValue)
				.findFirst()
				.orElse(null);
		String tickerClass = saved.stream()
				.filter(id -> id.getIdentifierType() == ExternalIdentifierType.TICKER_CLASS_CODE)
				.map(InstrumentExternalIdentifier::getIdentifierValue)
				.findFirst()
				.orElse(null);

		InstrumentLinkResponse link = new InstrumentLinkResponse(
				saved.getFirst().getId(),
				instrument.getId(),
				uid,
				figi,
				positionUid,
				tickerClass
		);
		InstrumentLinkReclassifyResponse reclassify = discoveryService.reclassifyAfterLink(
				uid,
				instrument.getId(),
				instrument.getTicker(),
				request.requestedRunId()
		);
		return new LinkWithReclassify(link, reclassify, createdNew);
	}

	/**
	 * Reuses an existing external identifier when it already points at {@code instrumentId}.
	 * Conflicting ownership (same value on another instrument) is a domain conflict.
	 * Multiple T-Invest UIDs may share FIGI / POSITION_UID for the same asset (e.g. CNGD+CETS).
	 */
	private InstrumentExternalIdentifier findOrCreate(
			UUID instrumentId,
			ExternalIdentifierType type,
			String value
	) {
		Optional<InstrumentExternalIdentifier> existing = identifierRepository
				.findBySourceAndIdentifierTypeAndIdentifierValue(
						ExternalBrokerSource.T_INVESTMENTS,
						type,
						value
				);
		if (existing.isPresent()) {
			InstrumentExternalIdentifier found = existing.get();
			if (!found.getInstrumentId().equals(instrumentId)) {
				throw DomainExceptions.conflict(
						TInvestErrorCodes.T_INVEST_INSTRUMENT_LINK_EXISTS,
						"External instrument identifier already linked: " + type + "=" + value
				);
			}
			return found;
		}
		return identifierRepository.save(new InstrumentExternalIdentifier(
				UUID.randomUUID(),
				instrumentId,
				ExternalBrokerSource.T_INVESTMENTS,
				type,
				value,
				Instant.now()
		));
	}

	private static boolean notBlank(String value) {
		return value != null && !value.isBlank();
	}

	public record LinkWithReclassify(
			InstrumentLinkResponse link,
			InstrumentLinkReclassifyResponse reclassify,
			boolean createdNew
	) {
	}
}
