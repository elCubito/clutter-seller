package com.clutterseller.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.clutterseller.item.Drafts;
import com.clutterseller.item.FailureReason;
import com.clutterseller.item.GenerationService;
import com.clutterseller.item.GenerationService.GenerationJob;
import com.clutterseller.photo.PhotoService;
import com.clutterseller.photo.PhotoVariant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

class GenerationWorkerTest {

	private static final UUID ITEM = UUID.randomUUID();

	private final List<UUID> photoIds = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

	private final List<Resource> photos = List.of(new ByteArrayResource(new byte[] { 0 }),
			new ByteArrayResource(new byte[] { 1 }), new ByteArrayResource(new byte[] { 2 }));

	private final GenerationService generation = mock();

	private final PhotoService photoService = mock();

	private final ListingGenerator generator = mock();

	private final GenerationWorker worker = new GenerationWorker(generation, photoService, generator,
			new AiProperties(true, Duration.ofSeconds(1), Duration.ofMinutes(30), 2));

	@BeforeEach
	void queueItem() {
		when(generation.startNext()).thenReturn(Optional.of(new GenerationJob(ITEM, "note", photoIds)));
		for (int i = 0; i < photos.size(); i++) {
			when(photoService.load(ITEM, photoIds.get(i), PhotoVariant.FULL)).thenReturn(photos.get(i));
		}
	}

	@Test
	void storesDraftMadeFromTheFirstPhotos() {
		when(generator.generate("note", photos.subList(0, 2))).thenReturn(Drafts.JACKET);

		worker.processNext();

		verify(generation).retryRateLimited(Duration.ofMinutes(30));
		verify(generation).complete(ITEM, Drafts.JACKET);
	}

	@Test
	void recordsReasonOfFailure() {
		when(generator.generate(any(), any())).thenThrow(new AiException(FailureReason.RATE_LIMITED, "limit"));

		worker.processNext();

		verify(generation).fail(ITEM, FailureReason.RATE_LIMITED);
	}

	@Test
	void unexpectedErrorDoesNotLeaveItemInTheQueue() {
		when(generator.generate(any(), any())).thenReturn(Drafts.JACKET);
		doThrow(new IllegalStateException("database")).when(generation).complete(any(), any());

		worker.processNext();

		verify(generation).fail(ITEM, FailureReason.UNAVAILABLE);
	}

	@Test
	void shutdownLeavesItemInTheQueue() {
		when(generator.generate(any(), any())).thenAnswer(invocation -> {
			Thread.currentThread().interrupt();
			throw new AiException(FailureReason.UNAVAILABLE, "interrupted");
		});

		worker.processNext();

		assertThat(Thread.interrupted()).isTrue();
		verify(generation, never()).fail(eq(ITEM), any());
	}

}
