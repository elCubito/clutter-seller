package com.clutterseller.form;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.clutterseller.form.FormFilling.Status;
import com.clutterseller.item.Marketplace;
import org.springframework.data.jpa.repository.JpaRepository;

interface FormJobRepository extends JpaRepository<FormJob, UUID> {

	Optional<FormJob> findByItemIdAndMarketplace(UUID itemId, Marketplace marketplace);

	Optional<FormJob> findFirstByStatusOrderByRequestedAtAscMarketplaceAsc(Status status);

	List<FormJob> findByStatus(Status status);

	List<FormJob> findAllByOrderByRequestedAtAscMarketplaceAsc();

	boolean existsByStatus(Status status);

}
