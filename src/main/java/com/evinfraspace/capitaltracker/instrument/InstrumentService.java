package com.evinfraspace.CapitalTracker.instrument;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.evinfraspace.CapitalTracker.common.error.DomainExceptions;
import com.evinfraspace.CapitalTracker.instrument.dto.CreateInstrumentRequest;
import com.evinfraspace.CapitalTracker.instrument.dto.InstrumentResponse;

@Service
public class InstrumentService {

	private final InstrumentRepository repository;

	public InstrumentService(InstrumentRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public InstrumentResponse create(CreateInstrumentRequest request) {
		String ticker = request.ticker().trim().toUpperCase();
		if (repository.existsByTickerAndCurrency(ticker, request.currency())) {
			throw DomainExceptions.conflict(
					"INSTRUMENT_EXISTS",
					"Instrument already exists for ticker=" + ticker + " currency=" + request.currency()
			);
		}
		String externalId = blankToNull(request.externalId());
		if (externalId != null && repository.findByExternalId(externalId).isPresent()) {
			throw DomainExceptions.conflict(
					"INSTRUMENT_EXTERNAL_ID_EXISTS",
					"Instrument externalId already exists: " + externalId
			);
		}

		Instrument instrument = new Instrument(
				UUID.randomUUID(),
				externalId,
				ticker,
				request.name().trim(),
				request.type(),
				request.currency()
		);
		return InstrumentResponse.from(repository.save(instrument));
	}

	@Transactional(readOnly = true)
	public List<InstrumentResponse> findAll() {
		return repository.findAll().stream().map(InstrumentResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public InstrumentResponse getById(UUID id) {
		return InstrumentResponse.from(requireInstrument(id));
	}

	@Transactional(readOnly = true)
	public Instrument requireInstrument(UUID id) {
		return repository.findById(id)
				.orElseThrow(() -> DomainExceptions.notFound("Instrument not found: " + id));
	}

	private static String blankToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
