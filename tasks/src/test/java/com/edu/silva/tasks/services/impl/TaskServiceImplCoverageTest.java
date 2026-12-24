package com.edu.silva.tasks.services.impl;

import com.edu.silva.tasks.domain.dtos.requests.AddTaskDTO;
import com.edu.silva.tasks.domain.dtos.requests.UpdateTaskDTO;
import com.edu.silva.tasks.domain.dtos.responses.DailyTaskStatisticsDTO;
import com.edu.silva.tasks.domain.dtos.responses.TaskResponseDTO;
import com.edu.silva.tasks.domain.entities.Task;
import com.edu.silva.tasks.domain.entities.TaskCompletion;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceImplCoverageTest {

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

    private Task task(TaskType type) {
        return task(type, UUID.randomUUID());
    }

    private Task task(TaskType type, UUID id) {
        Task task = new Task();
        task.setId(id);
        task.setUserId(userId);
        task.setSource(TaskSource.STUDY);
        task.setType(type);
        task.setStatus(TaskStatus.PENDING);
        task.setTitle("Task");
        task.setStartDate(date(RequestTimeZone.today().minusDays(2)));
        return task;
    }

    private void stubFind(Task task) {
        when(repository.findByIdAndUserIdAndSource(task.getId(), userId, TaskSource.STUDY))
                .thenReturn(Optional.of(task));
    }

    private void stubSave() {
        when(repository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private AddTaskDTO addDto(String title, String details, TaskType type, Date start, Date end,
                              List<Integer> days, Integer dayOfMonth, Integer goal) {
        return new AddTaskDTO(title, details, type, start, end, null, null, null, null, null,
                days, dayOfMonth, goal);
    }

    private UpdateRequest update() {
        return new UpdateRequest();
    }

    private static final class UpdateRequest {
        private String title;
        private String details;
        private TaskType type;
        private Date startDate;
        private Date endDate;
        private Boolean clearEndDate;
        private TaskStatus status;
        private LocalDate completionDate;
        private TaskPriority priority;
        private UUID clientId;
        private Boolean clearClient;
        private UUID projectId;
        private UUID stageId;
        private List<Integer> recurrenceDays;
        private Integer recurrenceDayOfMonth;
        private Integer weeklyGoal;

        UpdateRequest title(String value) {
            this.title = value;
            return this;
        }

        UpdateRequest details(String value) {
            this.details = value;
            return this;
        }

        UpdateRequest type(TaskType value) {
            this.type = value;
            return this;
        }

        UpdateRequest startDate(Date value) {
            this.startDate = value;
            return this;
        }

        UpdateRequest endDate(Date value) {
            this.endDate = value;
            return this;
        }

        UpdateRequest status(TaskStatus value) {
            this.status = value;
            return this;
        }

        UpdateRequest completionDate(LocalDate value) {
            this.completionDate = value;
            return this;
        }

        UpdateRequest priority(TaskPriority value) {
            this.priority = value;
            return this;
        }

        UpdateRequest clientId(UUID value) {
            this.clientId = value;
            return this;
        }

        UpdateRequest clearClient(Boolean value) {
            this.clearClient = value;
            return this;
        }

        UpdateRequest projectId(UUID value) {
            this.projectId = value;
            return this;
        }

        UpdateRequest stageId(UUID value) {
            this.stageId = value;
            return this;
        }

        UpdateRequest recurrenceDays(List<Integer> value) {
            this.recurrenceDays = value;
            return this;
        }

        UpdateRequest recurrenceDayOfMonth(Integer value) {
            this.recurrenceDayOfMonth = value;
            return this;
        }

        UpdateRequest weeklyGoal(Integer value) {
            this.weeklyGoal = value;
            return this;
        }

        UpdateRequest clearEndDate(Boolean value) {
            this.clearEndDate = value;
            return this;
        }

        UpdateTaskDTO build() {
            return new UpdateTaskDTO(title, details, type, startDate, endDate, clearEndDate, status, completionDate,
                    priority, clientId, clearClient, projectId, stageId, recurrenceDays,
                    recurrenceDayOfMonth, weeklyGoal);
        }
    }

    // ---- save ----

    @Test
    void shouldSaveUniqueTaskWithDefaultsAndTrimmedDetails() {
        AddTaskDTO dto = addDto("Task", "  notes  ", null, null, null, null, null, null);

        TaskResponseDTO result = service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("Task");
        assertThat(saved.getDetails()).isEqualTo("notes");
        assertThat(saved.getType()).isEqualTo(TaskType.UNIQUE);
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(saved.getPriority()).isEqualTo(TaskPriority.MEDIUM);
        assertThat(saved.getSource()).isEqualTo(TaskSource.STUDY);
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getStartDate()).isNotNull();
        assertThat(saved.getRecurrenceDays()).isNull();
        assertThat(saved.getRecurrenceDayOfMonth()).isNull();
        assertThat(saved.getWeeklyGoal()).isNull();
        assertThat(result.getType()).isEqualTo(TaskType.UNIQUE);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void shouldSaveTaskWithBudgetFieldsAndClearRecurrenceForDaily() {
        UserContext.setSource(TaskSource.BUDGETS);
        UUID clientId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        LocalDate today = RequestTimeZone.today();
        AddTaskDTO dto = new AddTaskDTO("Lembrete", "   ", TaskType.DAILY,
                date(today), date(today.plusDays(5)), null, TaskPriority.HIGH,
                clientId, projectId, stageId, List.of(1), 15, 3);

        TaskResponseDTO result = service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getDetails()).isNull();
        assertThat(saved.getType()).isEqualTo(TaskType.DAILY);
        assertThat(saved.getPriority()).isEqualTo(TaskPriority.HIGH);
        assertThat(saved.getClientId()).isEqualTo(clientId);
        assertThat(saved.getProjectId()).isEqualTo(projectId);
        assertThat(saved.getStageId()).isEqualTo(stageId);
        assertThat(saved.getSource()).isEqualTo(TaskSource.BUDGETS);
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(saved.getStartDate()).isEqualTo(dto.startDate());
        assertThat(saved.getEndDate()).isEqualTo(dto.endDate());
        assertThat(saved.getRecurrenceDays()).isNull();
        assertThat(saved.getRecurrenceDayOfMonth()).isNull();
        assertThat(saved.getWeeklyGoal()).isNull();
        assertThat(result.getType()).isEqualTo(TaskType.DAILY);
    }

    @Test
    void shouldNormalizeWeeklyRecurrenceDays() {
        AddTaskDTO dto = addDto("Weekly", null, TaskType.WEEKLY, null, null,
                Arrays.asList(7, 1, 1, 0, 8, null), 15, 3);

        TaskResponseDTO result = service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getRecurrenceDays()).containsExactly(1, 7);
        assertThat(saved.getRecurrenceDayOfMonth()).isNull();
        assertThat(saved.getWeeklyGoal()).isNull();
        assertThat(result.getRecurrenceDays()).containsExactly(1, 7);
    }

    @Test
    void shouldRejectWeeklyTaskWithoutWeekdays() {
        assertThatThrownBy(() -> service.save(addDto("Weekly", null, TaskType.WEEKLY, null, null, null, null, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class)
                .hasMessageContaining("Weekly tasks need at least one weekday");
        assertThatThrownBy(() -> service.save(addDto("Weekly", null, TaskType.WEEKLY, null, null, List.of(0, 8), null, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);

        verify(repository, never()).save(any(Task.class));
    }

    @Test
    void shouldNormalizeMonthlyRecurrence() {
        AddTaskDTO dto = addDto("Monthly", null, TaskType.MONTHLY, null, null, List.of(1), 31, 3);

        TaskResponseDTO result = service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getRecurrenceDays()).isNull();
        assertThat(saved.getRecurrenceDayOfMonth()).isEqualTo(31);
        assertThat(saved.getWeeklyGoal()).isNull();
        assertThat(result.getRecurrenceDayOfMonth()).isEqualTo(31);
    }

    @Test
    void shouldRejectMonthlyTaskOutsideDayRange() {
        assertThatThrownBy(() -> service.save(addDto("Monthly", null, TaskType.MONTHLY, null, null, null, null, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
        assertThatThrownBy(() -> service.save(addDto("Monthly", null, TaskType.MONTHLY, null, null, null, 0, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
        assertThatThrownBy(() -> service.save(addDto("Monthly", null, TaskType.MONTHLY, null, null, null, 32, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);

        verify(repository, never()).save(any(Task.class));
    }

    @Test
    void shouldNormalizeWeeklyGoalRecurrence() {
        AddTaskDTO dto = addDto("Goal", null, TaskType.WEEKLY_GOAL, null, null, List.of(1), 15, 7);

        TaskResponseDTO result = service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getRecurrenceDays()).isNull();
        assertThat(saved.getRecurrenceDayOfMonth()).isNull();
        assertThat(saved.getWeeklyGoal()).isEqualTo(7);
        assertThat(result.getWeeklyGoal()).isEqualTo(7);
    }

    @Test
    void shouldRejectWeeklyGoalOutsideRange() {
        assertThatThrownBy(() -> service.save(addDto("Goal", null, TaskType.WEEKLY_GOAL, null, null, null, null, null)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
        assertThatThrownBy(() -> service.save(addDto("Goal", null, TaskType.WEEKLY_GOAL, null, null, null, null, 0)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);
        assertThatThrownBy(() -> service.save(addDto("Goal", null, TaskType.WEEKLY_GOAL, null, null, null, null, 8)))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);

        verify(repository, never()).save(any(Task.class));
    }

    @Test
    void shouldClearRecurrenceFieldsForUniqueTask() {
        AddTaskDTO dto = addDto("Unique", null, TaskType.UNIQUE, null, null, List.of(1), 10, 5);

        service.save(dto);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(repository).save(captor.capture());
        Task saved = captor.getValue();
        assertThat(saved.getRecurrenceDays()).isNull();
        assertThat(saved.getRecurrenceDayOfMonth()).isNull();
        assertThat(saved.getWeeklyGoal()).isNull();
    }

    // ---- delete ----

    @Test
    void shouldDeleteTaskAndItsCompletions() {
        Task task = task(TaskType.UNIQUE);
        stubFind(task);

        service.delete(task.getId());

        verify(completionRepository).deleteByTaskId(task.getId());
        verify(repository).delete(task);
    }

    @Test
    void shouldThrowWhenDeletingUnknownTask() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verifyNoInteractions(completionRepository);
        verify(repository, never()).delete(any(Task.class));
    }

    // ---- findAll ----

    @Test
    void shouldListTasksUsingDefaultRangeAndClientTimeZone() {
        RequestTimeZone.set("America/Sao_Paulo");
        ZoneId zone = ZoneId.of("America/Sao_Paulo");
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today.minusDays(1)));
        Page<Task> page = new PageImpl<>(List.of(task), PageRequest.of(0, 10), 1);
        when(repository.findAllOverlappingPeriod(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(PageRequest.of(0, 10)))).thenReturn(page);

        Page<TaskResponseDTO> result = service.findAll(0, 10, null, null, null, null);

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(repository).findAllOverlappingPeriod(eq(userId), eq(TaskSource.STUDY),
                startCaptor.capture(), endCaptor.capture(), eq(PageRequest.of(0, 10)));
        Date expectedStart = Date.from(today.atStartOfDay(zone).toInstant());
        Date expectedEnd = Date.from(today.plusDays(8).atStartOfDay(zone).minusNanos(1).toInstant());
        assertThat(startCaptor.getValue()).isEqualTo(expectedStart);
        assertThat(endCaptor.getValue()).isEqualTo(expectedEnd);
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void shouldReturnEmptyPageWhenRangeIsInverted() {
        Page<TaskResponseDTO> result = service.findAll(0, 10,
                LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 9), null, null);

        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getContent()).isEmpty();
        verify(repository, never()).findAllOverlappingPeriod(any(), any(), any(), any(), any());
        verify(repository, never()).findAllOverlappingPeriodByProjectId(any(), any(), any(), any(), any(), any());
        verify(repository, never()).findAllOverlappingPeriodByStageId(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldFilterByStageTakingPrecedenceOverProject() {
        UUID projectId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 5, 10);
        Page<Task> empty = new PageImpl<>(List.of(), PageRequest.of(1, 5), 0);
        when(repository.findAllOverlappingPeriodByStageId(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(stageId), eq(PageRequest.of(1, 5)))).thenReturn(empty);

        service.findAll(1, 5, day, day.plusDays(1), projectId, stageId);

        verify(repository).findAllOverlappingPeriodByStageId(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(stageId), eq(PageRequest.of(1, 5)));
        verify(repository, never()).findAllOverlappingPeriodByProjectId(any(), any(), any(), any(), any(), any());
        verify(repository, never()).findAllOverlappingPeriod(any(), any(), any(), any(), any());
    }

    @Test
    void shouldFilterByProjectWhenStageIsNotProvided() {
        UUID projectId = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 5, 10);
        Page<Task> empty = new PageImpl<>(List.of(), PageRequest.of(0, 10), 0);
        when(repository.findAllOverlappingPeriodByProjectId(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(projectId), eq(PageRequest.of(0, 10)))).thenReturn(empty);

        service.findAll(0, 10, day, day.plusDays(1), projectId, null);

        verify(repository).findAllOverlappingPeriodByProjectId(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(projectId), eq(PageRequest.of(0, 10)));
        verify(repository, never()).findAllOverlappingPeriodByStageId(any(), any(), any(), any(), any(), any());
        verify(repository, never()).findAllOverlappingPeriod(any(), any(), any(), any(), any());
    }

    @Test
    void shouldMapTasksAndRefreshDelayedStatusesInList() {
        LocalDate today = RequestTimeZone.today();
        Task overdue = task(TaskType.UNIQUE);
        overdue.setEndDate(date(today.minusDays(1)));
        Task daily = task(TaskType.DAILY);
        daily.setStartDate(date(today));
        Page<Task> page = new PageImpl<>(List.of(overdue, daily), PageRequest.of(0, 10), 2);
        when(repository.findAllOverlappingPeriod(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), eq(PageRequest.of(0, 10)))).thenReturn(page);

        Page<TaskResponseDTO> result = service.findAll(0, 10, today.minusDays(2), today.plusDays(2), null, null);

        assertThat(result.getContent()).hasSize(2);
        TaskResponseDTO uniqueResponse = result.getContent().get(0);
        assertThat(uniqueResponse.getStatus()).isEqualTo(TaskStatus.DELAYED);

        TaskResponseDTO dailyResponse = result.getContent().get(1);
        assertThat(dailyResponse.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(dailyResponse.getDailyStatistics()).isNotNull();
        assertThat(dailyResponse.getDailyStatistics().getScheduledDays()).isEqualTo(1);
        assertThat(dailyResponse.getDailyStatistics().getCompletedDays()).isZero();
        assertThat(dailyResponse.getDailyStatistics().isCompletedToday()).isFalse();
        assertThat(dailyResponse.getDailyCompletions()).isEmpty();
    }

    // ---- findById ----

    @Test
    void shouldThrowWhenFindingUnknownTask() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(id))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
    }

    @Test
    void shouldDeriveDelayedStatusForUniqueTasksOnRead() {
        UUID id = UUID.randomUUID();
        LocalDate today = RequestTimeZone.today();

        Task pendingPastDue = task(TaskType.UNIQUE, id);
        pendingPastDue.setEndDate(date(today.minusDays(1)));
        pendingPastDue.setStatus(TaskStatus.PENDING);

        Task delayedFuture = task(TaskType.UNIQUE, id);
        delayedFuture.setEndDate(date(today.plusDays(1)));
        delayedFuture.setStatus(TaskStatus.DELAYED);

        Task workingPastDue = task(TaskType.UNIQUE, id);
        workingPastDue.setEndDate(date(today.minusDays(1)));
        workingPastDue.setStatus(TaskStatus.WORKING);

        when(repository.findByIdAndUserIdAndSource(id, userId, TaskSource.STUDY))
                .thenReturn(Optional.of(pendingPastDue), Optional.of(delayedFuture), Optional.of(workingPastDue));

        assertThat(service.findById(id).getStatus()).isEqualTo(TaskStatus.DELAYED);
        assertThat(service.findById(id).getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(service.findById(id).getStatus()).isEqualTo(TaskStatus.WORKING);
    }

    @Test
    void shouldComputeDailyStatisticsAndCompletionsForRecurringTask() {
        LocalDate today = RequestTimeZone.today();
        LocalDate start = today.minusDays(2);
        UUID id = UUID.randomUUID();
        Task task = task(TaskType.DAILY, id);
        task.setStartDate(date(start));

        TaskCompletion yesterday = new TaskCompletion();
        yesterday.setCompletionDate(today.minusDays(1));
        yesterday.setCompletedAt(date(today.minusDays(1)));
        TaskCompletion todayCompletion = new TaskCompletion();
        todayCompletion.setCompletionDate(today);
        todayCompletion.setCompletedAt(date(today));

        stubFind(task);
        when(completionRepository.existsByTaskIdAndCompletionDate(id, today)).thenReturn(true);
        when(completionRepository.countByTaskIdAndCompletionDateBetween(id, start, today)).thenReturn(2L);
        when(completionRepository.countByTaskIdAndCompletionDateBetween(id, start, today.minusDays(1))).thenReturn(1L);
        when(completionRepository.findByTaskIdAndCompletionDateBetweenOrderByCompletionDateAsc(id, start, today))
                .thenReturn(List.of(yesterday, todayCompletion));

        TaskResponseDTO result = service.findById(id);

        assertThat(result.getStatus()).isEqualTo(TaskStatus.DONE);
        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isEqualTo(3);
        assertThat(stats.getCompletedDays()).isEqualTo(2);
        assertThat(stats.getSkippedDays()).isEqualTo(1);
        assertThat(stats.isCompletedToday()).isTrue();
        assertThat(result.getDailyCompletions()).hasSize(2);
        assertThat(result.getDailyCompletions().get(0).getCompletionDate()).isEqualTo(today.minusDays(1));
        assertThat(result.getDailyCompletions().get(1).getCompletionDate()).isEqualTo(today);
    }

    @Test
    void shouldNotMarkRecurringTaskDoneWhenNotScheduledToday() {
        LocalDate today = RequestTimeZone.today();
        int otherWeekday = today.getDayOfWeek().getValue() % 7 + 1;
        Task task = task(TaskType.WEEKLY);
        task.setRecurrenceDays(List.of(otherWeekday));
        stubFind(task);

        TaskResponseDTO result = service.findById(task.getId());

        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        verify(completionRepository, never()).existsByTaskIdAndCompletionDate(any(), any(LocalDate.class));
    }

    @Test
    void shouldReturnEmptyCompletionsAndZeroStatisticsWhenTaskStartsAfterToday() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.plusDays(1)));
        stubFind(task);

        TaskResponseDTO result = service.findById(task.getId());

        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isZero();
        assertThat(stats.getCompletedDays()).isZero();
        assertThat(stats.getSkippedDays()).isZero();
        assertThat(stats.isCompletedToday()).isFalse();
        assertThat(result.getDailyCompletions()).isEmpty();
        verify(completionRepository, never()).countByTaskIdAndCompletionDateBetween(any(), any(), any());
        verify(completionRepository, never()).findByTaskIdAndCompletionDateBetweenOrderByCompletionDateAsc(any(), any(), any());
        verify(completionRepository, never()).existsByTaskIdAndCompletionDate(any(), any());
    }

    @Test
    void shouldTreatLegacyTaskWithoutTypeAsUnique() {
        Task task = task(null);
        stubFind(task);

        TaskResponseDTO result = service.findById(task.getId());

        assertThat(result.getType()).isEqualTo(TaskType.UNIQUE);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldComputeStatisticsForTaskEndedInPast() {
        LocalDate today = RequestTimeZone.today();
        LocalDate start = today.minusDays(5);
        LocalDate end = today.minusDays(2);
        UUID id = UUID.randomUUID();
        Task task = task(TaskType.DAILY, id);
        task.setStartDate(date(start));
        task.setEndDate(date(end));
        stubFind(task);
        when(completionRepository.countByTaskIdAndCompletionDateBetween(id, start, end)).thenReturn(2L);

        TaskResponseDTO result = service.findById(id);

        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isEqualTo(4);
        assertThat(stats.getCompletedDays()).isEqualTo(2);
        assertThat(stats.getSkippedDays()).isEqualTo(2);
        assertThat(stats.isCompletedToday()).isFalse();
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void shouldReturnZeroStatisticsForWeeklyGoalStartingInFuture() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.WEEKLY_GOAL);
        task.setStartDate(date(today.plusDays(1)));
        task.setWeeklyGoal(3);
        stubFind(task);

        TaskResponseDTO result = service.findById(task.getId());

        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isZero();
        assertThat(stats.getCompletedDays()).isZero();
        assertThat(stats.getSkippedDays()).isZero();
        assertThat(stats.isCompletedToday()).isFalse();
        assertThat(result.getDailyCompletions()).isEmpty();
        verify(completionRepository, never()).countByTaskIdAndCompletionDateBetween(any(), any(), any());
        verify(completionRepository, never()).existsByTaskIdAndCompletionDate(any(), any());
    }

    @Test
    void shouldComputeWeeklyGoalStatistics() {
        LocalDate today = RequestTimeZone.today();
        LocalDate start = today.minusWeeks(2);
        UUID id = UUID.randomUUID();
        Task task = task(TaskType.WEEKLY_GOAL, id);
        task.setStartDate(date(start));
        task.setWeeklyGoal(2);
        stubFind(task);
        when(completionRepository.countByTaskIdAndCompletionDateBetween(eq(id), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(1L);

        TaskResponseDTO result = service.findById(id);

        int firstWeekDays = 8 - today.getDayOfWeek().getValue();
        long scheduledPast = Math.min(2, firstWeekDays) + 2L;
        long currentWeekScheduled = Math.min(2, today.getDayOfWeek().getValue());
        long expectedScheduled = scheduledPast + currentWeekScheduled;
        long expectedSkipped = Math.max(0, scheduledPast - 2L);

        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isEqualTo(expectedScheduled);
        assertThat(stats.getCompletedDays()).isEqualTo(1);
        assertThat(stats.getSkippedDays()).isEqualTo(expectedSkipped);
        assertThat(stats.isCompletedToday()).isFalse();
    }

    @Test
    void shouldCapCurrentWeekScheduledByAvailableDays() {
        LocalDate today = RequestTimeZone.today();
        LocalDate start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        UUID id = UUID.randomUUID();
        Task task = task(TaskType.WEEKLY_GOAL, id);
        task.setStartDate(date(start));
        task.setWeeklyGoal(7);
        stubFind(task);
        when(completionRepository.countByTaskIdAndCompletionDateBetween(eq(id), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(0L);

        TaskResponseDTO result = service.findById(id);

        DailyTaskStatisticsDTO stats = result.getDailyStatistics();
        assertThat(stats).isNotNull();
        assertThat(stats.getScheduledDays()).isEqualTo(today.getDayOfWeek().getValue());
        assertThat(stats.getSkippedDays()).isZero();
    }

    @Test
    void shouldClampPageAndSizeOnFindAll() {
        LocalDate today = RequestTimeZone.today();
        when(repository.findAllOverlappingPeriod(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), any(Pageable.class))).thenReturn(Page.empty());

        service.findAll(-3, 0, today, today, null, null);
        service.findAll(0, 500, today, today, null, null);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository, times(2)).findAllOverlappingPeriod(eq(userId), eq(TaskSource.STUDY),
                any(Date.class), any(Date.class), captor.capture());
        assertThat(captor.getAllValues()).extracting(Pageable::getPageNumber).containsExactly(0, 0);
        assertThat(captor.getAllValues()).extracting(Pageable::getPageSize).containsExactly(1, 200);
    }

    @Test
    void shouldClearEndDateWhenRequested() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStatus(TaskStatus.DELAYED);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.minusDays(1)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().clearEndDate(true).endDate(date(today.minusDays(10))).build());

        assertThat(task.getEndDate()).isNull();
        assertThat(result.getEndDate()).isNull();
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    // ---- update: fields ----

    @Test
    void shouldUpdateFieldsAndClearClientLink() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setTitle("Old");
        task.setDetails("Old details");
        task.setPriority(TaskPriority.LOW);
        task.setClientId(UUID.randomUUID());
        task.setProjectId(UUID.randomUUID());
        task.setStageId(UUID.randomUUID());
        task.setEndDate(date(today.plusDays(5)));
        stubFind(task);
        stubSave();

        UUID newClientId = UUID.randomUUID();
        UUID newProjectId = UUID.randomUUID();
        UUID newStageId = UUID.randomUUID();
        Date newStart = date(today.minusDays(5));
        Date newEnd = date(today.plusDays(2));
        UpdateTaskDTO request = update()
                .title("New")
                .details("  new details  ")
                .priority(TaskPriority.HIGH)
                .clientId(newClientId)
                .clearClient(true)
                .projectId(newProjectId)
                .stageId(newStageId)
                .startDate(newStart)
                .endDate(newEnd)
                .build();

        TaskResponseDTO result = service.update(task.getId(), request);

        assertThat(task.getTitle()).isEqualTo("New");
        assertThat(task.getDetails()).isEqualTo("new details");
        assertThat(task.getPriority()).isEqualTo(TaskPriority.HIGH);
        assertThat(task.getClientId()).isNull();
        assertThat(task.getProjectId()).isEqualTo(newProjectId);
        assertThat(task.getStageId()).isEqualTo(newStageId);
        assertThat(task.getStartDate()).isEqualTo(newStart);
        assertThat(task.getEndDate()).isEqualTo(newEnd);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getTitle()).isEqualTo("New");
        assertThat(result.getClientId()).isNull();
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldClearDetailsWhenEmptyStringProvided() {
        Task task = task(TaskType.UNIQUE);
        task.setTitle("Keep");
        task.setDetails("Old");
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(), update().details("   ").build());

        assertThat(task.getTitle()).isEqualTo("Keep");
        assertThat(task.getDetails()).isNull();
        assertThat(result.getDetails()).isNull();
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldUpdateClientLinkWhenClearFlagIsNotTrue() {
        UUID oldClient = UUID.randomUUID();
        UUID newClient = UUID.randomUUID();
        Task task = task(TaskType.UNIQUE);
        task.setClientId(oldClient);
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().clientId(newClient).clearClient(false).build());

        assertThat(task.getClientId()).isEqualTo(newClient);
        assertThat(result.getClientId()).isEqualTo(newClient);
    }

    @Test
    void shouldResetCompletionAndDeleteRecordsWhenTypeBecomesRecurring() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStatus(TaskStatus.DONE);
        task.setCompletedDate(today.minusDays(2));
        task.setStartDate(date(today.minusDays(5)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(), update().type(TaskType.DAILY).build());

        assertThat(task.getType()).isEqualTo(TaskType.DAILY);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(task.getCompletedDate()).isNull();
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getCompletedDate()).isNull();
        assertThat(result.getDailyStatistics()).isNotNull();
        assertThat(result.getDailyStatistics().getScheduledDays()).isEqualTo(6);
        verify(completionRepository).deleteByTaskId(task.getId());
    }

    @Test
    void shouldResetDelayedStatusWhenSwitchingToRecurring() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStatus(TaskStatus.DELAYED);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.minusDays(1)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().type(TaskType.WEEKLY).recurrenceDays(List.of(1)).build());

        assertThat(task.getType()).isEqualTo(TaskType.WEEKLY);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        verify(completionRepository).deleteByTaskId(task.getId());
    }

    @Test
    void shouldDeleteCompletionsWhenWeeklyGoalChanges() {
        Task task = task(TaskType.WEEKLY_GOAL);
        task.setWeeklyGoal(3);
        stubFind(task);
        stubSave();

        service.update(task.getId(), update().weeklyGoal(4).build());

        assertThat(task.getWeeklyGoal()).isEqualTo(4);
        verify(completionRepository).deleteByTaskId(task.getId());
    }

    @Test
    void shouldDeleteCompletionsWhenRecurrenceDayOfMonthChanges() {
        Task task = task(TaskType.MONTHLY);
        task.setRecurrenceDayOfMonth(15);
        stubFind(task);
        stubSave();

        service.update(task.getId(), update().recurrenceDayOfMonth(20).build());

        assertThat(task.getRecurrenceDayOfMonth()).isEqualTo(20);
        verify(completionRepository).deleteByTaskId(task.getId());
    }

    @Test
    void shouldNotDeleteCompletionsWhenScheduleUnchanged() {
        Task task = task(TaskType.WEEKLY);
        task.setRecurrenceDays(List.of(1));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(), update().title("Novo").build());

        assertThat(task.getTitle()).isEqualTo("Novo");
        assertThat(result.getTitle()).isEqualTo("Novo");
        verify(completionRepository, never()).deleteByTaskId(any());
    }

    @Test
    void shouldTreatMissingTypeAsUniqueOnUpdate() {
        Task task = task(null);
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(), update().title("Novo").build());

        assertThat(task.getType()).isEqualTo(TaskType.UNIQUE);
        assertThat(result.getType()).isEqualTo(TaskType.UNIQUE);
        verify(completionRepository).deleteByTaskId(task.getId());
    }

    @Test
    void shouldRejectInvalidDateRangeOnUpdate() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today));
        stubFind(task);

        assertThatThrownBy(() -> service.update(task.getId(),
                update().endDate(date(today.minusDays(1))).build()))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class)
                .hasMessageContaining("End date cannot be before start date");

        verify(repository, never()).save(any(Task.class));
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldRejectInvalidRecurrenceOnUpdate() {
        Task task = task(TaskType.UNIQUE);
        stubFind(task);

        assertThatThrownBy(() -> service.update(task.getId(), update().type(TaskType.WEEKLY).build()))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class);

        verify(repository, never()).save(any(Task.class));
        verifyNoInteractions(completionRepository);
    }

    // ---- update: unique statuses ----

    @Test
    void shouldCompleteUniqueTaskWithExplicitDate() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.plusDays(5)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(today.minusDays(1)).build());

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(task.getCompletedDate()).isEqualTo(today.minusDays(1));
        assertThat(result.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(result.getCompletedDate()).isEqualTo(today.minusDays(1));
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldCompleteUniqueTaskUsingClientToday() {
        RequestTimeZone.set("America/Sao_Paulo");
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.plusDays(5)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.DONE).build());

        assertThat(task.getCompletedDate()).isEqualTo(today);
        assertThat(result.getCompletedDate()).isEqualTo(today);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.DONE);
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldReopenUniqueTaskClearingCompletedDate() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStatus(TaskStatus.DONE);
        task.setCompletedDate(today.minusDays(2));
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.plusDays(5)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.PENDING).build());

        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(task.getCompletedDate()).isNull();
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getCompletedDate()).isNull();
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldMoveUniqueTaskToWorkingEvenWhenPastDue() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.minusDays(1)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.WORKING).build());

        assertThat(task.getStatus()).isEqualTo(TaskStatus.WORKING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.WORKING);
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldMarkPendingUniqueTaskDelayedAfterUpdate() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.minusDays(1)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(), update().title("Update").build());

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DELAYED);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.DELAYED);
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldClearDelayedStatusWhenDueDateExtended() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.UNIQUE);
        task.setStatus(TaskStatus.DELAYED);
        task.setStartDate(date(today.minusDays(5)));
        task.setEndDate(date(today.minusDays(1)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().endDate(date(today.plusDays(5))).build());

        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        verifyNoInteractions(completionRepository);
    }

    // ---- update: recurring statuses ----

    @Test
    void shouldCompleteRecurringTaskCreatingCompletion() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();
        when(completionRepository.existsByTaskIdAndCompletionDate(task.getId(), today)).thenReturn(false);

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.DONE).build());

        ArgumentCaptor<TaskCompletion> captor = ArgumentCaptor.forClass(TaskCompletion.class);
        verify(completionRepository).save(captor.capture());
        assertThat(captor.getValue().getTask()).isSameAs(task);
        assertThat(captor.getValue().getCompletionDate()).isEqualTo(today);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getCompletedDate()).isNull();
        verify(completionRepository, never()).deleteByTaskId(any());
    }

    @Test
    void shouldNotDuplicateExistingRecurringCompletion() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();
        LocalDate day = today.minusDays(1);
        when(completionRepository.existsByTaskIdAndCompletionDate(task.getId(), day)).thenReturn(true);

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(day).build());

        verify(completionRepository, never()).save(any(TaskCompletion.class));
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void shouldRemoveRecurringCompletionWhenStatusPending() {
        LocalDate today = RequestTimeZone.today();
        LocalDate day = today.minusDays(1);
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.PENDING).completionDate(day).build());

        verify(completionRepository).deleteByTaskIdAndCompletionDate(task.getId(), day);
        verify(completionRepository, never()).save(any(TaskCompletion.class));
        assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
    }

    @Test
    void shouldMarkRecurringTaskWorkingDeletingCompletion() {
        LocalDate today = RequestTimeZone.today();
        LocalDate day = today.minusDays(1);
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.WORKING).completionDate(day).build());

        verify(completionRepository).deleteByTaskIdAndCompletionDate(task.getId(), day);
        verify(completionRepository, never()).save(any(TaskCompletion.class));
        assertThat(task.getStatus()).isEqualTo(TaskStatus.WORKING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.WORKING);
    }

    @Test
    void shouldKeepWorkingStatusWhenCompletingRecurringDay() {
        LocalDate today = RequestTimeZone.today();
        LocalDate day = today.minusDays(1);
        Task task = task(TaskType.DAILY);
        task.setStatus(TaskStatus.WORKING);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();

        TaskResponseDTO result = service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(day).build());

        verify(completionRepository).save(any(TaskCompletion.class));
        assertThat(task.getStatus()).isEqualTo(TaskStatus.WORKING);
        assertThat(result.getStatus()).isEqualTo(TaskStatus.WORKING);
    }

    @Test
    void shouldRejectDelayedStatusForRecurringTask() {
        Task task = task(TaskType.DAILY);
        stubFind(task);

        assertThatThrownBy(() -> service.update(task.getId(),
                update().status(TaskStatus.DELAYED).build()))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class)
                .hasMessageContaining("Recurring tasks only accept PENDING, WORKING or DONE");

        verify(repository, never()).save(any(Task.class));
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldRejectCompletionOnNonScheduledWeekday() {
        LocalDate today = RequestTimeZone.today();
        LocalDate monday = today.minusDays(7).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate tuesday = monday.plusDays(1);
        Task task = task(TaskType.WEEKLY);
        task.setStartDate(date(monday.minusDays(7)));
        task.setRecurrenceDays(List.of(1));
        stubFind(task);

        assertThatThrownBy(() -> service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(tuesday).build()))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class)
                .hasMessageContaining("Completion date must be a scheduled day of the task");

        verify(repository, never()).save(any(Task.class));
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldAcceptCompletionOnScheduledWeekday() {
        LocalDate today = RequestTimeZone.today();
        LocalDate monday = today.minusDays(7).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Task task = task(TaskType.WEEKLY);
        task.setStartDate(date(monday.minusDays(7)));
        task.setRecurrenceDays(List.of(1));
        stubFind(task);
        stubSave();

        service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(monday).build());

        ArgumentCaptor<TaskCompletion> captor = ArgumentCaptor.forClass(TaskCompletion.class);
        verify(completionRepository).save(captor.capture());
        assertThat(captor.getValue().getCompletionDate()).isEqualTo(monday);
    }

    @Test
    void shouldAcceptMonthlyCompletionOnLastDayOfShorterMonth() {
        LocalDate day = LocalDate.of(2021, 2, 28);
        Task task = task(TaskType.MONTHLY);
        task.setStartDate(date(LocalDate.of(2021, 2, 1)));
        task.setRecurrenceDayOfMonth(31);
        stubFind(task);
        stubSave();

        service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(day).build());

        ArgumentCaptor<TaskCompletion> captor = ArgumentCaptor.forClass(TaskCompletion.class);
        verify(completionRepository).save(captor.capture());
        assertThat(captor.getValue().getCompletionDate()).isEqualTo(day);
    }

    @Test
    void shouldRejectFutureRecurringCompletion() {
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);

        assertThatThrownBy(() -> service.update(task.getId(),
                update().status(TaskStatus.DONE).completionDate(today.plusDays(1)).build()))
                .isInstanceOf(CustomExceptions.InvalidTaskCompletionException.class)
                .hasMessageContaining("Completion date cannot be in the future");

        verify(repository, never()).save(any(Task.class));
        verifyNoInteractions(completionRepository);
    }

    @Test
    void shouldUseClientTodayForRecurringCompletionWithoutDate() {
        RequestTimeZone.set("America/Sao_Paulo");
        LocalDate today = RequestTimeZone.today();
        Task task = task(TaskType.DAILY);
        task.setStartDate(date(today.minusDays(2)));
        stubFind(task);
        stubSave();

        service.update(task.getId(), update().status(TaskStatus.DONE).build());

        ArgumentCaptor<TaskCompletion> captor = ArgumentCaptor.forClass(TaskCompletion.class);
        verify(completionRepository).save(captor.capture());
        assertThat(captor.getValue().getCompletionDate()).isEqualTo(today);
    }
}
