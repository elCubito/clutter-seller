package com.clutterseller.pricing;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.clutterseller.item.FailureReason;
import org.springframework.data.jpa.repository.JpaRepository;

interface PriceResearchRepository extends JpaRepository<PriceResearch, UUID> {

	Optional<PriceResearch> findFirstByStatusOrderByUpdatedAt(PriceResearchStatus status);

	List<PriceResearch> findByFailureReasonAndUpdatedAtBefore(FailureReason reason, Instant before);

}
