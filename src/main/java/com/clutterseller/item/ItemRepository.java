package com.clutterseller.item;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface ItemRepository extends JpaRepository<Item, UUID> {

	List<Item> findAllByOrderByCreatedAtDesc();

	@EntityGraph(attributePaths = "listings")
	List<Item> findByStatusOrderByCreatedAt(ItemStatus status);

	Optional<Item> findFirstByStatusInOrderByUpdatedAt(Collection<ItemStatus> statuses);

	List<Item> findByFailureReasonAndUpdatedAtBefore(FailureReason reason, Instant before);

}
