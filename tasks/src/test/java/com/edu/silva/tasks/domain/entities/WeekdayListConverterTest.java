package com.edu.silva.tasks.domain.entities;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeekdayListConverterTest {

    private final WeekdayListConverter converter = new WeekdayListConverter();

    @Test
    void shouldConvertToListCsvSortingAndRemovingDuplicates() {
        assertThat(converter.convertToDatabaseColumn(List.of(3, 1, 2, 1))).isEqualTo("1,2,3");
        assertThat(converter.convertToDatabaseColumn(List.of(7))).isEqualTo("7");
    }

    @Test
    void shouldReturnNullForNullOrEmptyList() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToDatabaseColumn(List.of())).isNull();
    }

    @Test
    void shouldParseCsvIgnoringSpacesAndEmptyValues() {
        assertThat(converter.convertToEntityAttribute("1,2,3")).containsExactly(1, 2, 3);
        assertThat(converter.convertToEntityAttribute(" 3 , 1 ,,2, ")).containsExactly(3, 1, 2);
    }

    @Test
    void shouldReturnNullForNullOrBlankDatabaseValue() {
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThat(converter.convertToEntityAttribute("   ")).isNull();
    }

    @Test
    void shouldRoundTripValues() {
        String dbValue = converter.convertToDatabaseColumn(List.of(5, 3, 5, 1));
        assertThat(converter.convertToEntityAttribute(dbValue)).containsExactly(1, 3, 5);
    }

    @Test
    void shouldFailOnNonNumericDatabaseValue() {
        assertThatThrownBy(() -> converter.convertToEntityAttribute("1,abc"))
                .isInstanceOf(NumberFormatException.class);
    }
}
