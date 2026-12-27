package com.clutterseller.photo;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface PhotoRepository extends JpaRepository<Photo, UUID> {

	List<Photo> findByItemIdOrderByPosition(UUID itemId);

	boolean existsByItemId(UUID itemId);

	boolean existsByIdAndItemId(UUID id, UUID itemId);

	List<Photo> findByItemIdInOrderByPosition(Collection<UUID> itemIds);

}
