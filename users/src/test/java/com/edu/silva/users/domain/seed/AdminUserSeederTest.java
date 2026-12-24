package com.edu.silva.users.domain.seed;

import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import com.edu.silva.users.repositories.CompanyRepository;
import com.edu.silva.users.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminUserSeederTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private CompanyRepository companyRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private AdminUserSeeder seeder;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
        seeder = new AdminUserSeeder(userRepository, companyRepository, passwordEncoder);
        ReflectionTestUtils.setField(seeder, "email", "admin@test.com");
        ReflectionTestUtils.setField(seeder, "password", "secret");
        ReflectionTestUtils.setField(seeder, "cpf", "529.982.247-25");
    }

    @Test
    void shouldSeedAdminWithNormalizedCpf() {
        when(userRepository.findAnyByEmail("admin@test.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret")).thenReturn("encoded");
        when(companyRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        seeder.seed();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User admin = captor.getValue();
        assertEquals("admin@test.com", admin.getEmail());
        assertEquals("52998224725", admin.getCpf());
        assertEquals(UserStatus.OK, admin.getStatus());
        assertTrue(admin.getRoles().contains(UserRole.ADMIN));
    }

    @Test
    void shouldNotFailWhenAdminAlreadyExists() {
        User existing = new User("Admin", "admin@test.com", "encoded", java.util.List.of(UserRole.ADMIN));
        when(userRepository.findAnyByEmail("admin@test.com")).thenReturn(Optional.of(existing));
        // CPF inválido na config não deve quebrar o boot quando o admin já existe.
        ReflectionTestUtils.setField(seeder, "cpf", "invalid");

        assertDoesNotThrow(() -> seeder.seed());

        verify(userRepository, never()).save(any(User.class));
        verifyNoInteractions(companyRepository);
    }
}
