package com.clutterseller.item;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ItemRepository extends JpaRepository<Item, UUID> {

	List<Item> findAllByOrderByCreatedAtDesc();

	@EntityGraph(attributePaths = "listings")
	List<Item> findByStatusOrderByCreatedAt(ItemStatus status);

	@Query("""
			select distinct i from Item i left join fetch i.listings
			where exists (select 1 from Listing l where l.item = i and l.status <> ListingStatus.PENDING)""")
	List<Item> findPublished();

	Optional<Item> findFirstByStatusInOrderByUpdatedAt(Collection<ItemStatus> statuses);

	List<Item> findByFailureReasonAndUpdatedAtBefore(FailureReason reason, Instant before);

}
