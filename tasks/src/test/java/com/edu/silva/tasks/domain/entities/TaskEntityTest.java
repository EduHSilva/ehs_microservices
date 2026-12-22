package com.edu.silva.tasks.domain.entities;

import com.edu.silva.tasks.domain.enums.TaskPriority;
import com.edu.silva.tasks.domain.enums.TaskSource;
import com.edu.silva.tasks.domain.enums.TaskStatus;
import com.edu.silva.tasks.domain.enums.TaskType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TaskEntityTest {

    @Test
    void shouldInitializeDefaultSourceAndPriority() {
        Task task = new Task();

        assertThat(task.getSource()).isEqualTo(TaskSource.STUDY);
        assertThat(task.getPriority()).isEqualTo(TaskPriority.MEDIUM);
        assertThat(task.getType()).isNull();
        assertThat(task.getStatus()).isNull();
        assertThat(task.getRecurrenceDays()).isNull();
    }

    @Test
    void shouldStoreAllTaskFields() {
        UUID id = UUID.randomUUID();
        Task task = new Task();
        task.setId(id);
        task.setTitle("Estudar");
        task.setDetails("detalhes");
        task.setType(TaskType.WEEKLY);
        task.setStatus(TaskStatus.PENDING);
        task.setSource(TaskSource.BUDGETS);
        task.setPriority(TaskPriority.HIGH);
        task.setRecurrenceDays(List.of(1, 3));
        task.setRecurrenceDayOfMonth(10);
        task.setWeeklyGoal(2);

        assertThat(task.getId()).isEqualTo(id);
        assertThat(task.getTitle()).isEqualTo("Estudar");
        assertThat(task.getDetails()).isEqualTo("detalhes");
        assertThat(task.getSource()).isEqualTo(TaskSource.BUDGETS);
        assertThat(task.getPriority()).isEqualTo(TaskPriority.HIGH);
        assertThat(task.getRecurrenceDays()).containsExactly(1, 3);
        assertThat(task.getRecurrenceDayOfMonth()).isEqualTo(10);
        assertThat(task.getWeeklyGoal()).isEqualTo(2);
    }

    @Test
    void shouldCreateTaskCompletionWithAllFields() {
        UUID id = UUID.randomUUID();
        UUID taskId = UUID.randomUUID();
        Task task = new Task();
        task.setId(taskId);
        LocalDate day = LocalDate.of(2026, 5, 10);
        Date completedAt = new Date(1000L);

        TaskCompletion completion = new TaskCompletion(id, task, day, completedAt);

        assertThat(completion.getId()).isEqualTo(id);
        assertThat(completion.getTask()).isSameAs(task);
        assertThat(completion.getCompletionDate()).isEqualTo(day);
        assertThat(completion.getCompletedAt()).isEqualTo(completedAt);
    }

    @Test
    void shouldCreateEmptyTaskCompletion() {
        TaskCompletion completion = new TaskCompletion();

        assertThat(completion.getId()).isNull();
        assertThat(completion.getTask()).isNull();
        assertThat(completion.getCompletionDate()).isNull();
        assertThat(completion.getCompletedAt()).isNull();
    }
}
