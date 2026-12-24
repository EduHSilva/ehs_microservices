package com.edu.silva.tasks.domain.dtos;

import com.edu.silva.tasks.domain.dtos.requests.AddTaskDTO;
import com.edu.silva.tasks.domain.dtos.requests.UpdateTaskDTO;
import com.edu.silva.tasks.domain.enums.TaskPriority;
import com.edu.silva.tasks.domain.enums.TaskType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class TaskDTOValidationTest {

    private Validator validator;

    @BeforeEach
    void setUp() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private Set<String> violatedPaths(Object dto) {
        return validator.validate(dto).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    private AddTaskDTO addTask(String title, String details, List<Integer> days, Integer dayOfMonth, Integer goal) {
        return new AddTaskDTO(title, details, TaskType.WEEKLY, null, null, null,
                TaskPriority.MEDIUM, null, null, null, days, dayOfMonth, goal);
    }

    private UpdateTaskDTO updateTask(String details, List<Integer> days, Integer dayOfMonth, Integer goal) {
        return new UpdateTaskDTO(null, details, null, null, null, null, null, null, null,
                null, null, null, null, days, dayOfMonth, goal);
    }

    @Test
    void shouldAcceptValidAddTaskDTO() {
        AddTaskDTO dto = new AddTaskDTO("Task", "a".repeat(2000), TaskType.WEEKLY,
                null, null, null, TaskPriority.HIGH, null, null, null,
                List.of(1, 7), 31, 7);

        assertThat(violatedPaths(dto)).isEmpty();
    }

    @Test
    void shouldRejectBlankTitleAndTooLongDetails() {
        assertThat(violatedPaths(addTask("   ", null, null, null, null))).contains("title");
        assertThat(violatedPaths(addTask("Task", "a".repeat(2001), null, null, null))).contains("details");
    }

    @Test
    void shouldRejectInvalidRecurrenceConstraintsInAddTaskDTO() {
        assertThat(violatedPaths(addTask("Task", null, List.of(0, 8), null, null)))
                .anyMatch(path -> path.startsWith("recurrenceDays"));
        assertThat(violatedPaths(addTask("Task", null, null, 0, null))).contains("recurrenceDayOfMonth");
        assertThat(violatedPaths(addTask("Task", null, null, 32, null))).contains("recurrenceDayOfMonth");
        assertThat(violatedPaths(addTask("Task", null, null, null, 0))).contains("weeklyGoal");
        assertThat(violatedPaths(addTask("Task", null, null, null, 8))).contains("weeklyGoal");
    }

    @Test
    void shouldAcceptEmptyUpdateTaskDTOBecauseAllFieldsAreOptional() {
        assertThat(violatedPaths(updateTask(null, null, null, null))).isEmpty();
    }

    @Test
    void shouldValidateUpdateTaskDTOConstraints() {
        assertThat(violatedPaths(updateTask("a".repeat(2001), null, null, null))).contains("details");
        assertThat(violatedPaths(updateTask(null, List.of(0), null, null)))
                .anyMatch(path -> path.startsWith("recurrenceDays"));
        assertThat(violatedPaths(updateTask(null, null, 32, null))).contains("recurrenceDayOfMonth");
        assertThat(violatedPaths(updateTask(null, null, null, 8))).contains("weeklyGoal");
    }
}
