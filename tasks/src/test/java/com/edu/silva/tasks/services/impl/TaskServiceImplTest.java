package com.edu.silva.tasks.services.impl;

import com.edu.silva.tasks.domain.dtos.requests.AddTaskDTO;
import com.edu.silva.tasks.domain.dtos.requests.UpdateTaskDTO;
import com.edu.silva.tasks.domain.entities.Task;
import com.edu.silva.tasks.domain.enums.TaskPriority;
import com.edu.silva.tasks.domain.enums.TaskSource;
import com.edu.silva.tasks.domain.enums.TaskStatus;
import com.edu.silva.tasks.domain.enums.TaskType;
import com.edu.silva.tasks.infra.config.RequestTimeZone;
import com.edu.silva.tasks.infra.config.UserContext;
import com.edu.silva.tasks.infra.exceptions.CustomExceptions;
import com.edu.silva.tasks.repositories.TaskCompletionRepository;
import com.edu.silva.tasks.repositories.TaskRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceImplTest {

    @Mock
    private TaskRepository repository;
    @Mock
    private TaskCompletionRepository completionRepository;

    private TaskServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new TaskServiceImpl(repository, completionRepository);
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
        UserContext.setSource(TaskSource.STUDY);
        RequestTimeZone.set("UTC");
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        RequestTimeZone.clear();
    }

    private Date date(LocalDate day) {
        return Date.from(day.atTime(12, 0).toInstant(ZoneOffset.UTC));
    }

    private Task uniqueTask(UUID id) {
        Task task = new Task();
        task.setId(id);
        task.setUserId(userId);
        task.setSource(TaskSource.STUDY);
        task.setType(TaskType.UNIQUE);
        task.setStatus(TaskStatus.PENDING);
        task.setTitle("Task");
        task.setStartDate(date(LocalDate.now(ZoneOffset.UTC).minusDays(1)));
        return task;
    }

    @Test
    void shouldRejectEndDateBeforeStartDateOnSave() {
        AddTaskDTO dto = new AddTaskDTO("Task", null, TaskType.UNIQUE,
                date(LocalDate.of(2026, 5, 10)), date(LocalDate.of(2026, 5, 9)),
                null, TaskPriority.MEDIUM, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.save(dto))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldDeleteCompletionsWhenDeletingTask() {
        UUID id = UUID.randomUUID();
        Task task = uniqueTask(id);
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY))
                .thenReturn(Optional.of(task));

        service.delete(id);

        verify(completionRepository).deleteByTaskId(id);
        verify(repository).delete(task);
    }

    @Test
    void shouldRejectFutureCompletionForUniqueTask() {
        UUID id = UUID.randomUUID();
        Task task = uniqueTask(id);
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY))
                .thenReturn(Optional.of(task));
        UpdateTaskDTO request = new UpdateTaskDTO(null, null, null, null, null, null,
                TaskStatus.DONE, LocalDate.now(ZoneOffset.UTC).plusDays(1), null,
                null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(id, request))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
    }

    @Test
    void shouldRejectExplicitDeletedStatusOnUpdate() {
        UUID id = UUID.randomUUID();
        Task task = uniqueTask(id);
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY))
                .thenReturn(Optional.of(task));
        UpdateTaskDTO request = new UpdateTaskDTO(null, null, null, null, null, null,
                TaskStatus.DELETED, null, null, null, null, null, null,
                List.of(1), null, null);

        assertThatThrownBy(() -> service.update(id, request))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
    }

    @Test
    void shouldClearCompletionsWhenRecurrenceChanges() {
        UUID id = UUID.randomUUID();
        Task task = uniqueTask(id);
        task.setType(TaskType.WEEKLY);
        task.setRecurrenceDays(List.of(1));
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY))
                .thenReturn(Optional.of(task));
        when(repository.save(task)).thenReturn(task);
        UpdateTaskDTO request = new UpdateTaskDTO(null, null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(2), null, null);

        service.update(id, request);

        verify(completionRepository).deleteByTaskId(id);
    }
}
