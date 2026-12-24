package com.edu.silva.tasks.domain.dtos.requests;

import com.edu.silva.tasks.domain.enums.TaskPriority;
import com.edu.silva.tasks.domain.enums.TaskStatus;
import com.edu.silva.tasks.domain.enums.TaskType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/** All fields are optional so a daily completion can be updated independently. */
public record UpdateTaskDTO(
        String title,
        /** Free text with notes and links; an empty string clears it. */
        @Size(max = 2000) String details,
        TaskType type,
        Date startDate,
        Date endDate,
        /** Sends true to clear the end date (endDate null alone means "unchanged"). */
        Boolean clearEndDate,
        TaskStatus status,
        LocalDate completionDate,
        TaskPriority priority,
        /** Client linked to the reminder; null keeps the current link. */
        UUID clientId,
        /** Sends true to remove the client link (clientId null alone means "unchanged"). */
        Boolean clearClient,
        UUID projectId,
        UUID stageId,
        /** ISO weekdays (1 = Monday .. 7 = Sunday) used by WEEKLY. */
        List<@Min(1) @Max(7) Integer> recurrenceDays,
        /** Day of month (1..31) used by MONTHLY. */
        @Min(1) @Max(31) Integer recurrenceDayOfMonth,
        /** Completions per week used by WEEKLY_GOAL. */
        @Min(1) @Max(7) Integer weeklyGoal
) {
}
