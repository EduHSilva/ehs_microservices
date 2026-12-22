package com.edu.silva.common;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultResponseTest {

    @Test
    void shouldCreateEmptyResponseWithNoArgsConstructor() {
        DefaultResponse<String> response = new DefaultResponse<>();

        assertThat(response.getMessage()).isNull();
        assertThat(response.getData()).isNull();
        assertThat(response.getLinks()).isNull();
    }

    @Test
    void shouldSupportSettersAndGetters() {
        DefaultResponse<String> response = new DefaultResponse<>();
        response.setMessage("ok");
        response.setData("payload");
        response.setLinks(Map.of("self", "/items/1"));

        assertThat(response.getMessage()).isEqualTo("ok");
        assertThat(response.getData()).isEqualTo("payload");
        assertThat(response.getLinks()).containsExactlyEntriesOf(Map.of("self", "/items/1"));
    }

    @Test
    void shouldCreateResponseWithMessageOnly() {
        DefaultResponse<String> response = new DefaultResponse<>("created");

        assertThat(response.getMessage()).isEqualTo("created");
        assertThat(response.getData()).isNull();
        assertThat(response.getLinks()).isNull();
    }

    @Test
    void shouldCreateResponseWithMessageAndData() {
        DefaultResponse<String> response = new DefaultResponse<>("created", "payload");

        assertThat(response.getMessage()).isEqualTo("created");
        assertThat(response.getData()).isEqualTo("payload");
        assertThat(response.getLinks()).isNull();
    }

    @Test
    void shouldBuildSelfEditAndDeleteLinksForEntity() {
        UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");

        DefaultResponse<String> response = new DefaultResponse<>(
                "saved", "payload", "http://api.example/users", id);

        String expectedUrl = "http://api.example/users/" + id;
        assertThat(response.getMessage()).isEqualTo("saved");
        assertThat(response.getData()).isEqualTo("payload");
        assertThat(response.getLinks())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "self", expectedUrl,
                        "edit", expectedUrl,
                        "delete", expectedUrl));
    }

    @Test
    void shouldBuildPaginationLinksForFirstPage() {
        List<String> items = List.of("a", "b");
        PageImpl<String> page = new PageImpl<>(items, PageRequest.of(0, 2), 5);

        DefaultResponse<PageResponse<String>> response =
                DefaultResponse.paged("listed", page, "http://api/items");

        assertThat(response.getMessage()).isEqualTo("listed");
        assertThat(response.getData().getTotal()).isEqualTo(5);
        assertThat(response.getData().getPage()).isZero();
        assertThat(response.getData().getSize()).isEqualTo(2);
        assertThat(response.getData().getItems()).containsExactly("a", "b");
        assertThat(response.getLinks())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "self", "http://api/items?page=0&size=2",
                        "next", "http://api/items?page=1&size=2"));
    }

    @Test
    void shouldBuildPaginationLinksForMiddlePage() {
        PageImpl<String> page = new PageImpl<>(List.of("c", "d"), PageRequest.of(1, 2), 5);

        DefaultResponse<PageResponse<String>> response =
                DefaultResponse.paged("listed", page, "http://api/items");

        assertThat(response.getLinks())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "self", "http://api/items?page=1&size=2",
                        "next", "http://api/items?page=2&size=2",
                        "prev", "http://api/items?page=0&size=2"));
    }

    @Test
    void shouldBuildPaginationLinksForLastPage() {
        PageImpl<String> page = new PageImpl<>(List.of("e"), PageRequest.of(2, 2), 5);

        DefaultResponse<PageResponse<String>> response =
                DefaultResponse.paged("listed", page, "http://api/items");

        assertThat(response.getLinks())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "self", "http://api/items?page=2&size=2",
                        "prev", "http://api/items?page=1&size=2"));
    }

    @Test
    void shouldBuildOnlySelfLinkWhenPageHasNoNeighbors() {
        PageImpl<String> page = new PageImpl<>(List.of("only"), PageRequest.of(0, 10), 1);

        DefaultResponse<PageResponse<String>> response =
                DefaultResponse.paged("listed", page, "http://api/items");

        assertThat(response.getLinks()).containsOnlyKeys("self");
        assertThat(response.getLinks().get("self")).isEqualTo("http://api/items?page=0&size=10");
    }

    @Test
    void shouldBuildOnlySelfLinkForEmptyPage() {
        PageImpl<String> page = new PageImpl<>(List.of(), PageRequest.of(0, 10), 0);

        DefaultResponse<PageResponse<String>> response =
                DefaultResponse.paged("listed", page, "http://api/items");

        assertThat(response.getData().getTotal()).isZero();
        assertThat(response.getData().getItems()).isEmpty();
        assertThat(response.getLinks()).containsOnlyKeys("self");
    }
}
