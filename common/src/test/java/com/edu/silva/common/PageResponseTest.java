package com.edu.silva.common;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PageResponseTest {

    @Test
    void shouldMapPageMetadataAndContent() {
        PageImpl<String> page = new PageImpl<>(
                List.of("a", "b"), PageRequest.of(2, 5), 12);

        PageResponse<String> response = new PageResponse<>(page);

        assertThat(response.getTotal()).isEqualTo(12);
        assertThat(response.getPage()).isEqualTo(2);
        assertThat(response.getSize()).isEqualTo(5);
        assertThat(response.getItems()).containsExactly("a", "b");
    }

    @Test
    void shouldMapEmptyPage() {
        PageImpl<String> page = new PageImpl<>(List.of(), PageRequest.of(0, 10), 0);

        PageResponse<String> response = new PageResponse<>(page);

        assertThat(response.getTotal()).isZero();
        assertThat(response.getPage()).isZero();
        assertThat(response.getSize()).isEqualTo(10);
        assertThat(response.getItems()).isEmpty();
    }

    @Test
    void shouldSupportAllArgsConstructor() {
        PageResponse<Integer> response = new PageResponse<>(7L, 1, 20, List.of(1, 2));

        assertThat(response.getTotal()).isEqualTo(7);
        assertThat(response.getPage()).isEqualTo(1);
        assertThat(response.getSize()).isEqualTo(20);
        assertThat(response.getItems()).containsExactly(1, 2);
    }

    @Test
    void shouldSupportNoArgsConstructorAndSetters() {
        PageResponse<String> response = new PageResponse<>();

        assertThat(response.getTotal()).isZero();
        assertThat(response.getPage()).isNull();
        assertThat(response.getSize()).isNull();
        assertThat(response.getItems()).isNull();

        response.setTotal(3L);
        response.setPage(0);
        response.setSize(15);
        response.setItems(List.of("x"));

        assertThat(response.getTotal()).isEqualTo(3);
        assertThat(response.getPage()).isZero();
        assertThat(response.getSize()).isEqualTo(15);
        assertThat(response.getItems()).containsExactly("x");
    }
}
