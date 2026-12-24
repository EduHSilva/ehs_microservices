package com.edu.silva.users.unit.controllers;

import com.edu.silva.users.controllers.InternalUserController;
import com.edu.silva.users.domain.dtos.responses.InternalUserProfileDTO;
import com.edu.silva.users.domain.dtos.responses.InternalUserSessionDTO;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.services.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import com.edu.silva.users.domain.enums.UserStatus;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalUserControllerTest {

    @Mock
    private UserService service;

    private InternalUserController controller;

    @BeforeEach
    void setUp() {
        controller = new InternalUserController(service);
        ReflectionTestUtils.setField(controller, "internalToken", "top-secret");
    }

    @Test
    void shouldRejectBlankConfiguredTokenEvenWhenHeaderMatches() {
        ReflectionTestUtils.setField(controller, "internalToken", " ");

        assertThatThrownBy(() -> controller.profiles(List.of(UUID.randomUUID()), " "))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Invalid internal token");
    }

    @Test
    void shouldRejectWrongToken() {
        assertThatThrownBy(() -> controller.profilesByRole(UserRole.STUDY, "wrong"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturnProfilesWithValidToken() {
        List<InternalUserProfileDTO> profiles = List.of(new InternalUserProfileDTO(UUID.randomUUID(), "edu", "edu@example.com", List.of(UserRole.STUDY), UserStatus.OK));
        List<UUID> ids = List.of(UUID.randomUUID());
        when(service.findInternalProfiles(ids)).thenReturn(profiles);

        var response = controller.profiles(ids, "top-secret");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).isEqualTo(profiles);
        verify(service).findInternalProfiles(ids);
    }

    @Test
    void shouldReturnProfilesByRole() {
        List<InternalUserProfileDTO> profiles = List.of(new InternalUserProfileDTO(UUID.randomUUID(), "edu", "edu@example.com", List.of(UserRole.STUDY), UserStatus.OK));
        when(service.findInternalProfilesByRole(UserRole.FINANCES)).thenReturn(profiles);

        var response = controller.profilesByRole(UserRole.FINANCES, "top-secret");

        assertThat(response.getBody().getData()).isEqualTo(profiles);
    }

    @Test
    void shouldReturnNotFoundWhenEmailProfileIsMissing() {
        when(service.findInternalProfileByEmail("x@x.com")).thenReturn(Optional.empty());

        var response = controller.profileByEmail("x@x.com", "top-secret");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldReturnEmailProfileWhenFound() {
        InternalUserProfileDTO profile = new InternalUserProfileDTO(UUID.randomUUID(), "edu", "edu@example.com", List.of(UserRole.STUDY), UserStatus.OK);
        when(service.findInternalProfileByEmail("x@x.com")).thenReturn(Optional.of(profile));

        var response = controller.profileByEmail("x@x.com", "top-secret");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).isSameAs(profile);
    }

    @Test
    void shouldRejectSessionLookupWithWrongToken() {
        assertThatThrownBy(() -> controller.session(UUID.randomUUID(), "wrong"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturnSessionWhenUserExists() {
        UUID id = UUID.randomUUID();
        InternalUserSessionDTO session = new InternalUserSessionDTO(id, UserStatus.OK, 3);
        when(service.findInternalSession(id)).thenReturn(Optional.of(session));

        var response = controller.session(id, "top-secret");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getData()).isEqualTo(session);
    }

    @Test
    void shouldReturnNotFoundWhenSessionUserIsMissing() {
        UUID id = UUID.randomUUID();
        when(service.findInternalSession(id)).thenReturn(Optional.empty());

        var response = controller.session(id, "top-secret");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
