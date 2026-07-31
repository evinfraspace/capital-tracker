package com.evinfraspace.CapitalTracker.marketprice;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketPriceRepository extends JpaRepository<MarketPrice, UUID> {

	Optional<MarketPrice> findByInstrumentIdAndPriceDate(UUID instrumentId, LocalDate priceDate);

	boolean existsByInstrumentIdAndPriceDate(UUID instrumentId, LocalDate priceDate);

	Optional<MarketPrice> findFirstByInstrumentIdAndPriceDateLessThanEqualOrderByPriceDateDesc(
			UUID instrumentId,
			LocalDate asOfDate
	);

	default Optional<MarketPrice> findLatestOnOrBefore(UUID instrumentId, LocalDate asOfDate) {
		return findFirstByInstrumentIdAndPriceDateLessThanEqualOrderByPriceDateDesc(instrumentId, asOfDate);
	}

	Optional<MarketPrice> findFirstByInstrumentIdAndPriceDateBetweenOrderByPriceDateDesc(
			UUID instrumentId,
			LocalDate fromInclusive,
			LocalDate toInclusive
	);

	default Optional<MarketPrice> findLatestInRange(
			UUID instrumentId,
			LocalDate fromInclusive,
			LocalDate toInclusive
	) {
		return findFirstByInstrumentIdAndPriceDateBetweenOrderByPriceDateDesc(
				instrumentId,
				fromInclusive,
				toInclusive
		);
	}

	@Query("""
			select p from MarketPrice p
			where (:instrumentId is null or p.instrumentId = :instrumentId)
			  and (cast(:fromDate as date) is null or p.priceDate >= :fromDate)
			  and (cast(:toDate as date) is null or p.priceDate <= :toDate)
			order by p.priceDate desc, p.instrumentId asc
			""")
	List<MarketPrice> search(
			@Param("instrumentId") UUID instrumentId,
			@Param("fromDate") LocalDate fromDate,
			@Param("toDate") LocalDate toDate
	);

	@Query("""
			select p from MarketPrice p
			where p.instrumentId in :instrumentIds
			  and p.priceDate <= :toDate
			order by p.instrumentId asc, p.priceDate asc
			""")
	List<MarketPrice> findAllByInstrumentIdInAndPriceDateLessThanEqual(
			@Param("instrumentIds") Collection<UUID> instrumentIds,
			@Param("toDate") LocalDate toDate
	);

	@Query("""
			select p from MarketPrice p
			where p.instrumentId in :instrumentIds
			  and p.priceDate >= :fromDate
			  and p.priceDate <= :toDate
			order by p.instrumentId asc, p.priceDate asc
			""")
	List<MarketPrice> findAllByInstrumentIdInAndPriceDateBetween(
			@Param("instrumentIds") Collection<UUID> instrumentIds,
			@Param("fromDate") LocalDate fromDate,
			@Param("toDate") LocalDate toDate
	);
}
