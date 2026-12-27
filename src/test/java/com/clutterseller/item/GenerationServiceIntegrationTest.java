package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.stream.IntStream;

import com.clutterseller.TestcontainersConfiguration;
import com.clutterseller.item.GenerationService.GenerationJob;
import com.clutterseller.photo.PhotoDetails;
import com.clutterseller.photo.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GenerationServiceIntegrationTest {

	@Autowired
	private GenerationService generation;

	@Autowired
	private ItemService itemService;

	@Autowired
	private ItemRepository items;

	@BeforeEach
	void emptyQueue() {
		items.deleteAll();
	}

	@Test
	void takesOldestItemWithPhotosInOrder() {
		ItemDetails first = create("first", 2);
		create("second", 1);

		GenerationJob job = generation.startNext().orElseThrow();

		assertThat(job).isEqualTo(new GenerationJob(first.id(), "first",
				first.photos().stream().map(PhotoDetails::id).toList()));
		assertThat(status(first.id())).isEqualTo(ItemStatus.PROCESSING);
	}

	@Test
	void hasNothingToDoWhenNoItemWaits() {
		UUID id = create("done", 1).id();
		generation.startNext();
		generation.complete(id, Drafts.JACKET);

		assertThat(generation.startNext()).isEmpty();
	}

	@Test
	void storesDraftWithAllItsParts() {
		UUID id = create(null, 1).id();
		generation.startNext();

		generation.complete(id, Drafts.JACKET);

		ItemDetails details = itemService.get(id);
		assertThat(details.status()).isEqualTo(ItemStatus.READY_FOR_REVIEW);
		assertThat(details.draft()).isEqualTo(Drafts.JACKET);
		assertThat(details.draft().attributes().keySet()).containsExactly("Rozmiar", "Kolor", "Marka");
		assertThat(itemService.findAll().getFirst().title()).isEqualTo(Drafts.JACKET.title());
	}

	@Test
	void takesInterruptedItemAgain() {
		UUID id = create(null, 1).id();
		generation.startNext();

		// As after a restart: nobody reported a result.
		assertThat(generation.startNext()).get().extracting(GenerationJob::itemId).isEqualTo(id);
	}

	@Test
	void failedItemWaitsForTheOwner() {
		UUID id = create(null, 1).id();
		generation.startNext();
		generation.fail(id, FailureReason.INVALID_OUTPUT);

		generation.retryRateLimited(Duration.ZERO);
		assertThat(generation.startNext()).isEmpty();
		assertThat(itemService.get(id).failureReason()).isEqualTo(FailureReason.INVALID_OUTPUT);

		generation.request(id);
		assertThat(generation.startNext()).isPresent();
		assertThat(itemService.get(id).failureReason()).isNull();
	}

	@Test
	void rateLimitedItemIsRetriedAfterDelay() {
		UUID id = create(null, 1).id();
		generation.startNext();
		generation.fail(id, FailureReason.RATE_LIMITED);

		generation.retryRateLimited(Duration.ofHours(1));
		assertThat(status(id)).isEqualTo(ItemStatus.GENERATION_FAILED);

		generation.retryRateLimited(Duration.ZERO);
		assertThat(status(id)).isEqualTo(ItemStatus.PROCESSING);
	}

	@Test
	void draftCanBeGeneratedAgainButNotTwiceAtOnce() {
		UUID id = create(null, 1).id();
		generation.startNext();
		generation.complete(id, Drafts.JACKET);

		generation.request(id);

		assertThat(status(id)).isEqualTo(ItemStatus.PROCESSING);
		assertThatThrownBy(() -> generation.request(id)).isInstanceOf(IllegalStatusTransitionException.class);
	}

	@Test
	void ignoresResultOfDeletedItem() {
		UUID id = create(null, 1).id();
		generation.startNext();
		itemService.delete(id);

		generation.complete(id, Drafts.JACKET);
		generation.fail(id, FailureReason.TIMEOUT);

		assertThat(items.findAll()).isEmpty();
	}

	private ItemDetails create(String note, int photoCount) {
		return itemService.create(note, IntStream.range(0, photoCount)
				.mapToObj(i -> new ByteArrayResource(TestImages.jpeg(20 + i, 10))).toList());
	}

	private ItemStatus status(UUID id) {
		return itemService.get(id).status();
	}

}
