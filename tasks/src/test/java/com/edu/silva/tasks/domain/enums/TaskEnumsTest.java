package com.edu.silva.tasks.domain.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TaskEnumsTest {

    @Test
    void shouldIdentifyRecurringTypes() {
        assertThat(TaskType.UNIQUE.isRecurring()).isFalse();
        assertThat(TaskType.DAILY.isRecurring()).isTrue();
        assertThat(TaskType.WEEKLY.isRecurring()).isTrue();
        assertThat(TaskType.MONTHLY.isRecurring()).isTrue();
        assertThat(TaskType.WEEKLY_GOAL.isRecurring()).isTrue();
    }

    @Test
    void shouldExposeStatusLabels() {
        assertThat(TaskStatus.PENDING.getStatus()).isEqualTo("pending");
        assertThat(TaskStatus.WORKING.getStatus()).isEqualTo("working");
        assertThat(TaskStatus.DONE.getStatus()).isEqualTo("done");
        assertThat(TaskStatus.DELAYED.getStatus()).isEqualTo("delayed");
        assertThat(TaskStatus.DELETED.getStatus()).isEqualTo("deleted");
    }
}
