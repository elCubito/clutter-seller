package com.clutterseller.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest(ItemController.class)
@AutoConfigureMockMvc(addFilters = false)
class ItemControllerTest {

	@Autowired
	private MockMvcTester mvc;

	@MockitoBean
	private ItemService itemService;

	@MockitoBean
	private GenerationService generationService;

	@Test
	void concurrentChangeIsConflict() {
		UUID id = UUID.randomUUID();
		doThrow(new ObjectOptimisticLockingFailureException("photo", id)).when(itemService).reorderPhotos(any(), any());

		assertThat(mvc.put().uri("/api/items/{id}/photos/order", id).contentType(MediaType.APPLICATION_JSON)
				.content("{\"photoIds\":[]}")).hasStatus(HttpStatus.CONFLICT)
				.hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
	}

}
