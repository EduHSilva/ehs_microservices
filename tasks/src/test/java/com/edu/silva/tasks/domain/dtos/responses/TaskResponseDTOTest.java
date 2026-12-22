package com.edu.silva.tasks.domain.dtos.responses;

import com.edu.silva.tasks.domain.entities.Task;
import com.edu.silva.tasks.domain.entities.TaskCompletion;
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

class TaskResponseDTOTest {

    @Test
    void shouldCopyTaskFieldsToResponse() {
        UUID id = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Date createdDate = new Date(1000L);
        Date startDate = new Date(2000L);
        Date endDate = new Date(3000L);
        LocalDate completedDate = LocalDate.of(2026, 5, 10);

        Task task = new Task();
        task.setId(id);
        task.setCreatedDate(createdDate);
        task.setTitle("Task");
        task.setDetails("details");
        task.setStartDate(startDate);
        task.setEndDate(endDate);
        task.setType(TaskType.WEEKLY);
        task.setStatus(TaskStatus.PENDING);
        task.setSource(TaskSource.BUDGETS);
        task.setPriority(TaskPriority.HIGH);
        task.setClientId(clientId);
        task.setCompletedDate(completedDate);
        task.setRecurrenceDays(List.of(1, 3));
        task.setRecurrenceDayOfMonth(10);
        task.setWeeklyGoal(3);
        task.setProjectId(projectId);
        task.setStageId(stageId);

        TaskResponseDTO response = new TaskResponseDTO(task);

        assertThat(response.getId()).isEqualTo(id);
        assertThat(response.getCreatedDate()).isEqualTo(createdDate);
        assertThat(response.getTitle()).isEqualTo("Task");
        assertThat(response.getDetails()).isEqualTo("details");
        assertThat(response.getStartDate()).isEqualTo(startDate);
        assertThat(response.getEndDate()).isEqualTo(endDate);
        assertThat(response.getType()).isEqualTo(TaskType.WEEKLY);
        assertThat(response.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(response.getPriority()).isEqualTo(TaskPriority.HIGH);
        assertThat(response.getClientId()).isEqualTo(clientId);
        assertThat(response.getCompletedDate()).isEqualTo(completedDate);
        assertThat(response.getRecurrenceDays()).containsExactly(1, 3);
        assertThat(response.getRecurrenceDayOfMonth()).isEqualTo(10);
        assertThat(response.getWeeklyGoal()).isEqualTo(3);
        assertThat(response.getProjectId()).isEqualTo(projectId);
        assertThat(response.getStageId()).isEqualTo(stageId);
    }

    @Test
    void shouldExposeDailyStatisticsValues() {
        DailyTaskStatisticsDTO statistics = new DailyTaskStatisticsDTO(10, 6, 3, true);

        assertThat(statistics.getScheduledDays()).isEqualTo(10);
        assertThat(statistics.getCompletedDays()).isEqualTo(6);
        assertThat(statistics.getSkippedDays()).isEqualTo(3);
        assertThat(statistics.isCompletedToday()).isTrue();
    }

    @Test
    void shouldCopyCompletionToDailyCompletionDTO() {
        LocalDate day = LocalDate.of(2026, 5, 10);
        Date completedAt = new Date(1234L);
        TaskCompletion completion = new TaskCompletion();
        completion.setCompletionDate(day);
        completion.setCompletedAt(completedAt);

        DailyTaskCompletionDTO dto = new DailyTaskCompletionDTO(completion);

        assertThat(dto.getCompletionDate()).isEqualTo(day);
        assertThat(dto.getCompletedAt()).isEqualTo(completedAt);
    }
}
