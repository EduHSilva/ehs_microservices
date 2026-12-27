package com.edu.silva.users.unit.services;

import com.edu.silva.users.repositories.UserRepository;
import com.edu.silva.users.services.impl.AuthServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import com.edu.silva.users.domain.entities.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private AuthServiceImpl service;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void shouldReturnUserDetailsWhenUserExists() {
        String email = "test@example.com";

        UserDetails user = mock(UserDetails.class);

        when(userRepository.findByEmail(email)).thenReturn(user);

        UserDetails result = service.loadUserByUsername(email);

        assertNotNull(result);
        assertEquals(user, result);

        verify(userRepository, times(1)).findByEmail(email);
    }

    @Test
    void shouldThrowExceptionWhenUserNotFound() {
        String email = "notfound@example.com";

        when(userRepository.findByEmail(email)).thenReturn(null);

        UsernameNotFoundException ex = assertThrows(
                UsernameNotFoundException.class,
                () -> service.loadUserByUsername(email)
        );

        assertEquals("Usuário não encontrado com o e-mail: " + email, ex.getMessage());
        verify(userRepository, times(1)).findByEmail(email);
    }

    @Test
    void shouldReturnUserDetailsForCpfDigitsAndMasked() {
        User user = new User("Edu", "edu@example.com", "encoded", List.of());
        user.setId(UUID.randomUUID());
        when(userRepository.findByCpf("52998224725")).thenReturn(Optional.of(user));

        assertEquals(user, service.loadUserByUsername("52998224725"));
        assertEquals(user, service.loadUserByUsername("529.982.247-25"));
        verify(userRepository, times(2)).findByCpf("52998224725");
    }

    @Test
    void shouldThrowWhenCpfIsNotFound() {
        when(userRepository.findByCpf("52998224725")).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(
                UsernameNotFoundException.class,
                () -> service.loadUserByUsername("529.982.247-25"));

        assertEquals("Usuário não encontrado", ex.getMessage());
    }

    @Test
    void shouldThrowWhenIdentifierIsInvalidCpf() {
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("123.456.789-00"));
        verifyNoInteractions(userRepository);
    }
}