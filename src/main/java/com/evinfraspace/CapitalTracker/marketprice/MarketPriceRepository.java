package com.evinfraspace.CapitalTracker.marketprice;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketPriceRepository extends JpaRepository<MarketPrice, UUID> {

	boolean existsByInstrumentIdAndPriceDateAndSource(UUID instrumentId, LocalDate priceDate, String source);

	@Query("""
			select p from MarketPrice p
			where p.instrumentId = :instrumentId
			  and p.priceDate <= :asOfDate
			order by p.priceDate desc
			""")
	List<MarketPrice> findCandidatesOnOrBefore(
			@Param("instrumentId") UUID instrumentId,
			@Param("asOfDate") LocalDate asOfDate
	);

	default Optional<MarketPrice> findLatestOnOrBefore(UUID instrumentId, LocalDate asOfDate) {
		List<MarketPrice> candidates = findCandidatesOnOrBefore(instrumentId, asOfDate);
		return candidates.stream().findFirst();
	}

	@Query("""
			select p from MarketPrice p
			where (:instrumentId is null or p.instrumentId = :instrumentId)
			  and (:fromDate is null or p.priceDate >= :fromDate)
			  and (:toDate is null or p.priceDate <= :toDate)
			order by p.priceDate desc, p.instrumentId asc
			""")
	List<MarketPrice> search(
			@Param("instrumentId") UUID instrumentId,
			@Param("fromDate") LocalDate fromDate,
			@Param("toDate") LocalDate toDate
	);
}
