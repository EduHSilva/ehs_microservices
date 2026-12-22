package com.edu.silva.users.services.impl;

import com.edu.silva.users.services.impl.CsvUtils;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvUtilsTest {

    @Test
    void shouldEscapeQuotesAndNulls() {
        assertThat(CsvUtils.escape(null)).isEmpty();
        assertThat(CsvUtils.escape("a\"b")).isEqualTo("\"a\"\"b\"");
        assertThat(CsvUtils.escape(10)).isEqualTo("\"10\"");
    }

    @Test
    void shouldFormatDates() {
        assertThat(CsvUtils.date(null)).isEmpty();
        Date date = new Date(0L);
        assertThat(CsvUtils.date(date)).isEqualTo("1970-01-01T00:00:00Z");
    }

    @Test
    void shouldJoinCollections() {
        assertThat(CsvUtils.join(null)).isEmpty();
        assertThat(CsvUtils.join(List.of())).isEmpty();
        assertThat(CsvUtils.join(List.of("a", 2))).isEqualTo("a, 2");
    }

    @Test
    void shouldBuildCsvLine() {
        assertThat(CsvUtils.line("a", null, 3)).isEqualTo("\"a\";;\"3\"\n");
    }
}
