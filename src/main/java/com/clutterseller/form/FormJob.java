package com.clutterseller.form;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.clutterseller.form.FormFilling.Status;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.Marketplace;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A form to fill in, and what became of it. There is at most one for an item and a marketplace, until the owner is
 * done with it. Refers to the item only by id, because it belongs to another module.
 */
@Entity
@Table(name = "form_filling")
class FormJob {

	@Id
	private UUID id;

	// Null until the first save; see Item.
	@Version
	private Long version;

	@Column(name = "item_id", nullable = false, updatable = false)
	private UUID itemId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private Marketplace marketplace;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private Status status;

	@Enumerated(EnumType.STRING)
	@Column(name = "failure_reason", length = 32)
	private FailureReason failureReason;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "to_check", nullable = false)
	private List<String> toCheck;

	/** Work on it has begun at some point, so the item may be online even if the form failed or was stopped. */
	@Column(name = "maybe_published", nullable = false)
	private boolean maybePublished;

	/** Of the content the form was filled in with; null before that. */
	@Column(length = 64)
	private String fingerprint;

	@Column(name = "requested_at", nullable = false)
	private Instant requestedAt;

	protected FormJob() {
		// for JPA
	}

	FormJob(UUID itemId, Marketplace marketplace, Instant now) {
		this.id = UUID.randomUUID();
		this.itemId = Objects.requireNonNull(itemId);
		this.marketplace = Objects.requireNonNull(marketplace);
		request(now);
	}

	/** Puts the form at the end of the queue. */
	final void request(Instant now) {
		requestAgain();
		this.requestedAt = Objects.requireNonNull(now);
	}

	/** Puts the form back at its place in the queue. */
	final void requestAgain() {
		change(Status.QUEUED, null, List.of());
		this.fingerprint = null;
	}

	void start(String contentFingerprint) {
		change(Status.RUNNING, null, List.of());
		this.fingerprint = Objects.requireNonNull(contentFingerprint);
		this.maybePublished = true;
	}

	void stop() {
		change(Status.STOPPED, null, List.of());
	}

	void finish(Status result, List<String> remarks) {
		change(result, null, remarks);
		if (result == Status.LOGIN_REQUIRED) {
			this.maybePublished = false;
		}
	}

	void addRemark(String remark) {
		this.toCheck = Stream.concat(toCheck.stream(), Stream.of(remark)).toList();
	}

	void fail(FailureReason reason) {
		change(Status.FAILED, Objects.requireNonNull(reason), List.of());
	}

	private void change(Status newStatus, FailureReason reason, List<String> remarks) {
		this.status = newStatus;
		this.failureReason = reason;
		this.toCheck = List.copyOf(remarks);
	}

	boolean isUnfinished() {
		return status == Status.QUEUED || status == Status.RUNNING;
	}

	/** Status in view of the present content of the item. */
	Status statusFor(FormContent current) {
		return status == Status.FILLED && !current.fingerprint().equals(fingerprint) ? Status.OUTDATED : status;
	}

	boolean isMaybePublished() {
		return maybePublished;
	}

	UUID getId() {
		return id;
	}

	UUID getItemId() {
		return itemId;
	}

	Marketplace getMarketplace() {
		return marketplace;
	}

	Status getStatus() {
		return status;
	}

	FailureReason getFailureReason() {
		return failureReason;
	}

	List<String> getToCheck() {
		return toCheck;
	}

}
