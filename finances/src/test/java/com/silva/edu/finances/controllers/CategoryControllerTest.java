package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.AddCategoryRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateCategoryRequestDTO;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.CategoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryControllerTest {

    @Mock
    private CategoryService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new CategoryController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private CategoryResponseDTO dto(UUID id, String title) {
        CategoryResponseDTO dto = new CategoryResponseDTO();
        dto.setId(id);
        dto.setTitle(title);
        dto.setColor("#FFF");
        dto.setGoal(10);
        dto.setIncome(false);
        dto.setClassification(CategoryClassification.ESSENTIAL);
        return dto;
    }

    @Test
    void listsCategoriesPaged() {
        UUID id = UUID.randomUUID();
        when(service.findAll(0, 10)).thenReturn(new PageImpl<>(List.of(dto(id, "Mercado")),
                PageRequest.of(0, 10), 1));

        client.get().uri("/categories")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find all categories successfully")
                .jsonPath("$.data.items[0].title").isEqualTo("Mercado")
                .jsonPath("$.links.self").isEqualTo("/categories?page=0&size=10");
    }

    @Test
    void findsCategoryById() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(dto(id, "Mercado"));

        client.get().uri("/categories/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Category find successfully")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/categories/" + id);
    }

    @Test
    void returnsNotFoundForMissingCategory() {
        UUID id = UUID.randomUUID();
        when(service.findById(id))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Category", id));

        client.get().uri("/categories/{id}", id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Category não encontrado: " + id);
    }

    @Test
    void savesCategory() {
        UUID id = UUID.randomUUID();
        when(service.save(any(AddCategoryRequestDTO.class))).thenReturn(dto(id, "Salário"));

        client.post().uri("/categories")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"title":"Salário","color":"#0F0","goal":0,"classification":"ESSENTIAL","income":true}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Category successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString());

        ArgumentCaptor<AddCategoryRequestDTO> captor = ArgumentCaptor.forClass(AddCategoryRequestDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Salário");
        assertThat(captor.getValue().income()).isTrue();
        assertThat(captor.getValue().classification()).isEqualTo(CategoryClassification.ESSENTIAL);
    }

    @Test
    void rejectsInvalidCategoryPayload() {
        client.post().uri("/categories")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"title":"","color":"#0F0","goal":10}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).save(any());
    }

    @Test
    void updatesCategory() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateCategoryRequestDTO.class))).thenReturn(dto(id, "Nova"));

        client.put().uri("/categories/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"title":"Nova","goal":5,"color":"#000","classification":"RECREATION","income":false}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Category successfully updated")
                .jsonPath("$.data.title").isEqualTo("Nova");

        ArgumentCaptor<UpdateCategoryRequestDTO> captor = ArgumentCaptor.forClass(UpdateCategoryRequestDTO.class);
        verify(service).update(eq(id), captor.capture());
        assertThat(captor.getValue().classification()).isEqualTo(CategoryClassification.RECREATION);
    }

    @Test
    void rejectsInvalidCategoryUpdate() {
        UUID id = UUID.randomUUID();
        client.put().uri("/categories/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"title":"","goal":5,"color":"#000"}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).update(any(), any());
    }

    @Test
    void deletesCategory() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/categories/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Category successfully deleted");

        verify(service).delete(id);
    }
}
