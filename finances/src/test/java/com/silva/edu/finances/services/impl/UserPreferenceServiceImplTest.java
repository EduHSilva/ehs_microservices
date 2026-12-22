package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.UpdateUserPreferenceRequestDTO;
import com.silva.edu.finances.domain.dtos.response.UserPreferenceResponseDTO;
import com.silva.edu.finances.domain.entities.UserPreference;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.repositories.UserPreferenceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserPreferenceServiceImplTest {

    @Mock
    private UserPreferenceRepository repository;

    private UserPreferenceServiceImpl service;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new UserPreferenceServiceImpl(repository);
        UserContext.setUser(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void getCurrentReturnsStoredPreferences() {
        when(repository.findById(userId)).thenReturn(Optional.of(new UserPreference(userId, false, "BRL")));

        UserPreferenceResponseDTO response = service.getCurrent();

        assertThat(response.showBusinessAccount()).isFalse();
        assertThat(response.currency()).isEqualTo("BRL");
        verify(repository, never()).save(any());
    }

    @Test
    void getCurrentReturnsDefaultsWhenNoPreferencesExist() {
        when(repository.findById(userId)).thenReturn(Optional.empty());

        UserPreferenceResponseDTO response = service.getCurrent();

        assertThat(response.showBusinessAccount()).isTrue();
        assertThat(response.currency()).isEqualTo("BRL");
        verify(repository, never()).save(any());
    }

    @Test
    void getCurrentRequiresAuthenticatedUser() {
        UserContext.clear();

        assertThatThrownBy(() -> service.getCurrent())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Authenticated user is not available");

        verifyNoInteractions(repository);
    }

    @Test
    void updateCurrentPersistsChangesOnExistingPreferences() {
        UserPreference stored = new UserPreference(userId, true, "BRL");
        when(repository.findById(userId)).thenReturn(Optional.of(stored));
        when(repository.save(any(UserPreference.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserPreferenceResponseDTO response = service.updateCurrent(
                new UpdateUserPreferenceRequestDTO(Boolean.FALSE, "BRL"));

        assertThat(response.showBusinessAccount()).isFalse();
        assertThat(response.currency()).isEqualTo("BRL");
        assertThat(stored.isShowBusinessAccount()).isFalse();
        assertThat(stored.getCurrency()).isEqualTo("BRL");
        ArgumentCaptor<UserPreference> captor = ArgumentCaptor.forClass(UserPreference.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue()).isSameAs(stored);
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    @Test
    void updateCurrentCreatesDefaultWhenNoPreferencesExist() {
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(repository.save(any(UserPreference.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserPreferenceResponseDTO response = service.updateCurrent(
                new UpdateUserPreferenceRequestDTO(Boolean.FALSE, "BRL"));

        assertThat(response.showBusinessAccount()).isFalse();
        assertThat(response.currency()).isEqualTo("BRL");
        ArgumentCaptor<UserPreference> captor = ArgumentCaptor.forClass(UserPreference.class);
        verify(repository).save(captor.capture());
        UserPreference saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.isShowBusinessAccount()).isFalse();
        assertThat(saved.getCurrency()).isEqualTo("BRL");
    }

    @Test
    void updateCurrentRequiresAuthenticatedUser() {
        UserContext.clear();

        assertThatThrownBy(() -> service.updateCurrent(new UpdateUserPreferenceRequestDTO(Boolean.TRUE, "BRL")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Authenticated user is not available");

        verifyNoInteractions(repository);
    }
}
