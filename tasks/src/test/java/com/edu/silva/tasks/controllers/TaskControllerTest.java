package com.edu.silva.tasks.controllers;

import com.edu.silva.tasks.domain.dtos.requests.AddTaskDTO;
import com.edu.silva.tasks.domain.dtos.requests.UpdateTaskDTO;
import com.edu.silva.tasks.domain.dtos.responses.TaskResponseDTO;
import com.edu.silva.tasks.infra.exceptions.CustomExceptions;
import com.edu.silva.tasks.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.tasks.services.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TaskControllerTest {

    @Mock
    private TaskService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter(mapper);
        mockMvc = MockMvcBuilders.standaloneSetup(new TaskController(service))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .setMessageConverters(converter)
                .build();
    }

    private TaskResponseDTO response(UUID id, String title) {
        TaskResponseDTO dto = new TaskResponseDTO();
        dto.setId(id);
        dto.setTitle(title);
        return dto;
    }

    @Test
    void shouldListTasksWithDefaultPagination() throws Exception {
        UUID id = UUID.randomUUID();
        Page<TaskResponseDTO> page = new PageImpl<>(List.of(response(id, "Task")), PageRequest.of(0, 10), 1);
        when(service.findAll(0, 10, null, null, null, null)).thenReturn(page);

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Find all tasks successfully"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.data.items[0].title").value("Task"))
                .andExpect(jsonPath("$.links.self").value("/tasks?page=0&size=10"))
                .andExpect(jsonPath("$.links.next").doesNotExist())
                .andExpect(jsonPath("$.links.prev").doesNotExist());

        verify(service).findAll(0, 10, null, null, null, null);
    }

    @Test
    void shouldListTasksWithPaginationAndFilters() throws Exception {
        UUID projectId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Page<TaskResponseDTO> page = new PageImpl<>(
                List.of(response(UUID.randomUUID(), "Task")), PageRequest.of(1, 2), 5);

        when(service.findAll(1, 2, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 9), projectId, stageId))
                .thenReturn(page);

        mockMvc.perform(get("/")
                        .param("page", "1")
                        .param("size", "2")
                        .param("start", "2026-10-02")
                        .param("end", "2026-10-09")
                        .param("projectId", projectId.toString())
                        .param("stageId", stageId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.links.self").value("/tasks?page=1&size=2"))
                .andExpect(jsonPath("$.links.next").value("/tasks?page=2&size=2"))
                .andExpect(jsonPath("$.links.prev").value("/tasks?page=0&size=2"));

        verify(service).findAll(1, 2, LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 9), projectId, stageId);
    }

    @Test
    void shouldReturnTaskById() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(response(id, "Task"));

        mockMvc.perform(get("/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Task find successfully"))
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.title").value("Task"))
                .andExpect(jsonPath("$.links.self").value("/tasks/" + id))
                .andExpect(jsonPath("$.links.edit").value("/tasks/" + id))
                .andExpect(jsonPath("$.links.delete").value("/tasks/" + id));

        verify(service).findById(id);
    }

    @Test
    void shouldCreateTask() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.save(any(AddTaskDTO.class))).thenReturn(response(id, "Nova"));

        mockMvc.perform(post("/")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Nova\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Task successfully saved"))
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.title").value("Nova"))
                .andExpect(jsonPath("$.links.self").value("/tasks/" + id));

        ArgumentCaptor<AddTaskDTO> captor = ArgumentCaptor.forClass(AddTaskDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Nova");
    }

    @Test
    void shouldRejectCreateRequestWithBlankTitle() throws Exception {
        mockMvc.perform(post("/")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"));

        verify(service, never()).save(any());
    }

    @Test
    void shouldRejectMalformedCreateRequest() throws Exception {
        mockMvc.perform(post("/")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"));

        verify(service, never()).save(any());
    }

    @Test
    void shouldUpdateTask() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateTaskDTO.class))).thenReturn(response(id, "Atualizada"));

        mockMvc.perform(put("/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Atualizada\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Task successfully updated"))
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.title").value("Atualizada"))
                .andExpect(jsonPath("$.links.self").value("/tasks/" + id));

        ArgumentCaptor<UpdateTaskDTO> captor = ArgumentCaptor.forClass(UpdateTaskDTO.class);
        verify(service).update(eq(id), captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Atualizada");
    }

    @Test
    void shouldDeleteTask() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Task successfully deleted"));

        verify(service).delete(id);
    }

    @Test
    void shouldReturnNotFoundWhenTaskDoesNotExist() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenThrow(new CustomExceptions.EntityNotFoundException("Task", id));

        mockMvc.perform(get("/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task não encontrado: " + id));
    }

    @Test
    void shouldReturnBadRequestWhenUpdateIsInvalid() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateTaskDTO.class)))
                .thenThrow(new CustomExceptions.InvalidTaskCompletionException("End date cannot be before start date"));

        mockMvc.perform(put("/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Nova\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("End date cannot be before start date"));
    }

    @Test
    void shouldReturnInternalErrorForUnexpectedFailure() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenThrow(new IllegalStateException("boom"));

        mockMvc.perform(get("/{id}", id))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }
}
