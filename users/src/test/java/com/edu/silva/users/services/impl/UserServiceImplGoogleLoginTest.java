package com.edu.silva.users.services.impl;

import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.dtos.requests.AuthRequestDTO;
import com.edu.silva.users.domain.dtos.requests.GoogleLinkRequestDTO;
import com.edu.silva.users.domain.dtos.requests.RegisterRequestDTO;
import com.edu.silva.users.domain.dtos.responses.LoginResponseDTO;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import com.edu.silva.users.domain.producers.UserProducer;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.security.TokenService;
import com.edu.silva.users.repositories.CompanyRepository;
import com.edu.silva.users.repositories.UserRepository;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserServiceImplGoogleLoginTest {

    @Mock
    private UserRepository repository;
    @Mock
    private CompanyRepository companyRepository;
    @Mock
    private UserProducer producer;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private TokenService tokenService;

    private UserServiceImpl service;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
        service = spy(new UserServiceImpl(
                repository, companyRepository, producer, authenticationManager, tokenService));
    }

    @Test
    void shouldLoginWhenGoogleSubIsLinkedToAccount() {
        User user = linkedUser("edu@test.com", "g-sub", "edu@test.com", UserRole.FINANCES);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateToken(user, AppScope.FINANCES)).thenReturn("jwt-token");
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FINANCES, null));

        assertTrue(result.isPresent());
        assertEquals("jwt-token", result.get().token());
        assertEquals("edu@test.com", result.get().email());
        assertTrue(result.get().googleLinked());
        assertEquals("edu@test.com", result.get().googleEmail());
        verify(repository).save(user);
    }

    @Test
    void shouldLoginWhenGoogleEmailDiffersFromAccountEmail() {
        // Identidade é o sub; o e-mail do Google não precisa bater com o da conta.
        User user = linkedUser("conta@test.com", "g-sub", "pessoa.google@test.com", UserRole.STUDY);

        doReturn(payload("g-sub", "pessoa.google@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateToken(user, AppScope.STUDY)).thenReturn("jwt-token");
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.STUDY, null));

        assertTrue(result.isPresent());
        assertEquals("jwt-token", result.get().token());
        assertEquals("conta@test.com", result.get().email());
        verify(repository, never()).findAnyByEmail(any());
    }

    @Test
    void shouldRejectGoogleLoginForUnknownSubWithoutProvisioning() {
        doReturn(payload("unknown-sub", "novo@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("unknown-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("novo@test.com")).thenReturn(null);

        CustomExceptions.GoogleAccountNotLinkedException ex = assertThrows(
                CustomExceptions.GoogleAccountNotLinkedException.class,
                () -> service.login(new AuthRequestDTO(null, null, "google-token", AppScope.FITNESS, UserRole.HEALTH_USER)));

        assertEquals("Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.",
                ex.getMessage());
        verify(repository, never()).save(any(User.class));
        verify(tokenService, never()).generateToken(any(User.class), any(AppScope.class));
    }

    @Test
    void shouldRequireGoogleLinkWithPasswordWhenVerifiedEmailMatchesActiveAccount() {
        User user = localUser("edu@test.com", "encoded", UserRole.FINANCES);

        doReturn(payload("g-sub", "Edu@Test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(user);

        CustomExceptions.GoogleLinkRequiredException ex = assertThrows(
                CustomExceptions.GoogleLinkRequiredException.class,
                () -> service.login(new AuthRequestDTO(null, null, "google-token", AppScope.FINANCES, null)));

        assertEquals("Já existe uma conta com este e-mail. Confirme sua senha para vincular o Google e entrar.",
                ex.getMessage());
        assertNull(user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
        verify(tokenService, never()).generateToken(any(User.class), any(AppScope.class));
    }

    @Test
    void shouldRejectGoogleLoginWhenMatchingEmailAccountIsNotActive() {
        User blocked = localUser("edu@test.com", "encoded", UserRole.FINANCES);
        blocked.setStatus(UserStatus.BLOCKED);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(blocked);

        assertThrows(CustomExceptions.GoogleAccountNotLinkedException.class, () -> service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FINANCES, null)));

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldLinkGoogleDuringLoginAndAuthenticate() {
        String password = "senhaSegura";
        User user = localUser("edu@test.com", new BCryptPasswordEncoder().encode(password), UserRole.FINANCES);

        doReturn(payload("g-sub", "EDU@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(user);
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tokenService.generateToken(user, AppScope.FINANCES)).thenReturn("jwt-token");

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, password, "google-token", AppScope.FINANCES, null));

        assertTrue(result.isPresent());
        assertEquals("jwt-token", result.get().token());
        assertEquals("g-sub", user.getGoogleSub());
        assertEquals("edu@test.com", user.getGoogleEmail());
        assertNotNull(user.getGoogleLinkedAt());
        assertNotNull(user.getLastLogin());
        assertTrue(result.get().googleLinked());
        verify(repository, org.mockito.Mockito.times(2)).save(user);
        verify(tokenService).generateToken(user, AppScope.FINANCES);
    }

    @Test
    void shouldRejectLinkDuringLoginWhenPasswordIsWrong() {
        String password = "senhaSegura";
        User user = localUser("edu@test.com", new BCryptPasswordEncoder().encode(password), UserRole.FINANCES);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(user);

        CustomExceptions.InvalidPasswordException ex = assertThrows(
                CustomExceptions.InvalidPasswordException.class,
                () -> service.login(new AuthRequestDTO(null, "errada", "google-token", AppScope.FINANCES, null)));

        assertEquals("Senha incorreta. Tente novamente.", ex.getMessage());
        assertNull(user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
        verify(tokenService, never()).generateToken(any(User.class), any(AppScope.class));
    }

    @Test
    void shouldReturn401WhenLinkDuringLoginEmailDoesNotExist() {
        doReturn(payload("g-sub", "novo@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("novo@test.com")).thenReturn(null);

        assertThrows(CustomExceptions.GoogleAccountNotLinkedException.class, () -> service.login(
                new AuthRequestDTO(null, "senha123", "google-token", AppScope.FINANCES, null)));

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldIgnorePasswordWhenGoogleSubIsAlreadyLinked() {
        User user = linkedUser("edu@test.com", "g-sub", "edu@test.com", UserRole.FINANCES);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateToken(user, AppScope.FINANCES)).thenReturn("jwt-token");
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, "qualquer-senha", "google-token", AppScope.FINANCES, null));

        assertTrue(result.isPresent());
        assertEquals("jwt-token", result.get().token());
        verify(repository, never()).findByEmail(any());
    }

    @Test
    void shouldRejectLinkDuringLoginWhenAccountAlreadyHasAnotherGoogleSub() {
        String password = "senhaSegura";
        User user = localUser("edu@test.com", new BCryptPasswordEncoder().encode(password), UserRole.FINANCES);
        user.setGoogleSub("old-sub");

        doReturn(payload("new-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("new-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(user);

        CustomExceptions.ConflictException ex = assertThrows(CustomExceptions.ConflictException.class,
                () -> service.login(new AuthRequestDTO(null, password, "google-token", AppScope.FINANCES, null)));

        assertEquals("Já existe uma conta Google vinculada. Desvincule antes de vincular outra.", ex.getMessage());
        assertEquals("old-sub", user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldLinkDuringLoginThenSendAppAccessEmailWhenRoleIsMissing() {
        String password = "senhaSegura";
        User user = localUser("edu@test.com", new BCryptPasswordEncoder().encode(password), UserRole.STUDY);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());
        when(repository.findByEmail("edu@test.com")).thenReturn(user);
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tokenService.generateAppAccessToken(user, AppScope.FINANCES, "FINANCES")).thenReturn("token");

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, password, "google-token", AppScope.FINANCES, UserRole.FINANCES));

        assertTrue(result.isEmpty());
        assertEquals("g-sub", user.getGoogleSub());
        verify(repository).save(user);
        verify(producer).publishAppAccessEmail(user, "FINANCES", "FINANCES", "token");
        verify(tokenService, never()).generateToken(any(User.class), any(AppScope.class));
    }

    @Test
    void shouldRejectGoogleTokenWithUnverifiedEmailOnLogin() {
        GoogleIdToken.Payload payload = payload("g-sub", "edu@test.com");
        payload.setEmailVerified(false);
        doReturn(payload).when(service).verifyToken("google-token");

        CustomExceptions.InvalidGmailTokenException ex = assertThrows(
                CustomExceptions.InvalidGmailTokenException.class,
                () -> service.login(new AuthRequestDTO(null, null, "google-token", AppScope.FINANCES, null)));

        assertEquals("Token do Google inválido", ex.getMessage());
        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectInvalidGoogleToken() {
        doReturn(null).when(service).verifyToken("google-token");

        assertThrows(CustomExceptions.InvalidGmailTokenException.class, () -> service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FITNESS, UserRole.HEALTH_USER)));

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectGoogleTokenWithoutSubject() {
        GoogleIdToken.Payload payload = payload("g-sub", "edu@test.com");
        payload.setSubject(null);
        doReturn(payload).when(service).verifyToken("google-token");

        assertThrows(CustomExceptions.InvalidGmailTokenException.class, () -> service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FITNESS, UserRole.HEALTH_USER)));

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectLoginWhenLinkedAccountIsDeleted() {
        User deleted = linkedUser("edu@test.com", "g-sub", "edu@test.com", UserRole.STUDY);
        deleted.setStatus(UserStatus.DELETED);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(deleted));

        assertThrows(CustomExceptions.AccountNotActiveException.class, () -> service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.STUDY, null)));

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldSendAppAccessEmailWhenLinkedAccountLacksRole() {
        User user = linkedUser("edu@test.com", "g-sub", "edu@test.com", UserRole.STUDY);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateAppAccessToken(user, AppScope.FINANCES, "FINANCES")).thenReturn("token");

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FINANCES, UserRole.FINANCES));

        assertTrue(result.isEmpty());
        verify(producer).publishAppAccessEmail(user, "FINANCES", "FINANCES", "token");
        verify(tokenService, never()).generateToken(any(User.class), any(AppScope.class));
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldOfferStudentRoleWhenLinkedFitnessAccountHasNoRole() {
        User user = linkedUser("edu@test.com", "g-sub", "edu@test.com", UserRole.STUDY);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateAppAccessToken(user, AppScope.FITNESS, "HEALTH_USER")).thenReturn("token");

        Optional<LoginResponseDTO> result = service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.FITNESS, null));

        assertTrue(result.isEmpty());
        verify(producer).publishAppAccessEmail(user, "FITNESS", "HEALTH_USER", "token");
    }

    @Test
    void shouldKeepLoginResponseFieldsFromAccount() {
        User user = linkedUser("conta@test.com", "g-sub", "google@test.com", UserRole.BUDGETS);
        user.setCpf("52998224725");

        doReturn(payload("g-sub", "google@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(user));
        when(tokenService.generateToken(user, AppScope.BUDGETS)).thenReturn("jwt-token");
        when(repository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LoginResponseDTO result = service.login(new AuthRequestDTO(
                null, null, "google-token", AppScope.BUDGETS, UserRole.BUDGETS)).orElseThrow();

        assertEquals("conta@test.com", result.email());
        assertEquals("52998224725", result.cpf());
        assertTrue(result.googleLinked());
        assertEquals("google@test.com", result.googleEmail());
        verify(tokenService).generateToken(eq(user), eq(AppScope.BUDGETS));
    }


    @Test
    void shouldLinkGoogleAccountWhenEmailMatchesAccount() {
        UUID id = UUID.randomUUID();
        User user = localUser("Edu@Test.com", "encoded", UserRole.BUDGETS);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());

        service.linkGoogle(id, new GoogleLinkRequestDTO("google-token"));

        assertEquals("g-sub", user.getGoogleSub());
        assertEquals("edu@test.com", user.getGoogleEmail());
        assertNotNull(user.getGoogleLinkedAt());
        verify(repository).save(user);
    }

    @Test
    void shouldRejectLinkingGoogleAccountWithDifferentEmail() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);

        doReturn(payload("g-sub", "Outro@Google.com")).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());

        CustomExceptions.BadRequestException ex = assertThrows(CustomExceptions.BadRequestException.class,
                () -> service.linkGoogle(id, new GoogleLinkRequestDTO("google-token")));

        assertEquals("Use uma conta Google com o mesmo e-mail da sua conta EHS.", ex.getMessage());
        assertNull(user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectLinkingGoogleAccountWithUnverifiedEmail() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);
        GoogleIdToken.Payload payload = payload("g-sub", "edu@test.com");
        payload.setEmailVerified(false);

        doReturn(payload).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));

        CustomExceptions.InvalidGmailTokenException ex = assertThrows(CustomExceptions.InvalidGmailTokenException.class,
                () -> service.linkGoogle(id, new GoogleLinkRequestDTO("google-token")));

        assertEquals("Token do Google inválido", ex.getMessage());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldBeIdempotentWhenLinkingSameGoogleAccount() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);
        user.setId(id);
        user.setGoogleSub("g-sub");
        user.setGoogleEmail("google@test.com");

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));

        service.linkGoogle(id, new GoogleLinkRequestDTO("google-token"));

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectLinkingWhenUserAlreadyHasAnotherGoogleAccount() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);
        user.setId(id);
        user.setGoogleSub("old-sub");

        doReturn(payload("new-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));

        CustomExceptions.ConflictException ex = assertThrows(CustomExceptions.ConflictException.class,
                () -> service.linkGoogle(id, new GoogleLinkRequestDTO("google-token")));

        assertEquals("Já existe uma conta Google vinculada. Desvincule antes de vincular outra.", ex.getMessage());
        assertEquals("old-sub", user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectLinkingGoogleOwnedByAnotherUser() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);
        User other = localUser("outro@test.com", "encoded", UserRole.STUDY);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(other));

        CustomExceptions.ConflictException ex = assertThrows(CustomExceptions.ConflictException.class,
                () -> service.linkGoogle(id, new GoogleLinkRequestDTO("google-token")));

        assertEquals("Conta Google já vinculada a outro usuário", ex.getMessage());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldRejectLinkingGoogleWithInvalidToken() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);

        doReturn(null).when(service).verifyToken("bad-token");
        when(repository.findById(id)).thenReturn(Optional.of(user));

        assertThrows(CustomExceptions.InvalidGmailTokenException.class,
                () -> service.linkGoogle(id, new GoogleLinkRequestDTO("bad-token")));
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldUnlinkGoogleWhenAccountHasLocalPassword() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", "encoded", UserRole.BUDGETS);
        user.setId(id);
        user.setGoogleSub("g-sub");
        user.setGoogleEmail("google@test.com");
        user.setGoogleLinkedAt(new java.util.Date());

        when(repository.findById(id)).thenReturn(Optional.of(user));

        service.unlinkGoogle(id);

        assertNull(user.getGoogleSub());
        assertNull(user.getGoogleEmail());
        assertNull(user.getGoogleLinkedAt());
        verify(repository).save(user);
    }

    @Test
    void shouldBlockUnlinkWhenAccountHasNoLocalPassword() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", null, UserRole.BUDGETS);
        user.setId(id);
        user.setGoogleSub("g-sub");
        user.setGoogleEmail("google@test.com");

        when(repository.findById(id)).thenReturn(Optional.of(user));

        CustomExceptions.ConflictException ex = assertThrows(CustomExceptions.ConflictException.class,
                () -> service.unlinkGoogle(id));

        assertEquals("Defina uma senha antes de desvincular o Google: a conta ficaria sem método de acesso",
                ex.getMessage());
        assertEquals("g-sub", user.getGoogleSub());
        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldBeIdempotentWhenUnlinkingWithoutGoogleLink() {
        UUID id = UUID.randomUUID();
        User user = localUser("edu@test.com", null, UserRole.BUDGETS);

        when(repository.findById(id)).thenReturn(Optional.of(user));

        service.unlinkGoogle(id);

        verify(repository, never()).save(any(User.class));
    }

    @Test
    void shouldLinkGoogleAccountOnSignupWhenTokenIsProvided() {
        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByEmail("edu@test.com")).thenReturn(Optional.empty());
        when(repository.existsByCpf("52998224725")).thenReturn(false);
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.empty());

        service.save(new RegisterRequestDTO("Edu@Test.com", "Edu", "123", "529.982.247-25",
                UserRole.STUDY, null, "google-token"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(repository).save(captor.capture());
        User saved = captor.getValue();
        assertEquals("52998224725", saved.getCpf());
        assertEquals("g-sub", saved.getGoogleSub());
        assertEquals("edu@test.com", saved.getGoogleEmail());
        assertNotNull(saved.getGoogleLinkedAt());
        verify(producer).publishMessageEmail(saved);
    }

    @Test
    void shouldRejectSignupWithGoogleLinkedToAnotherUser() {
        User other = linkedUser("outro@test.com", "g-sub", "edu@test.com", UserRole.STUDY);

        doReturn(payload("g-sub", "edu@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByEmail("edu@test.com")).thenReturn(Optional.empty());
        when(repository.existsByCpf("52998224725")).thenReturn(false);
        when(repository.findAnyByGoogleSub("g-sub")).thenReturn(Optional.of(other));

        CustomExceptions.ConflictException ex = assertThrows(CustomExceptions.ConflictException.class,
                () -> service.save(new RegisterRequestDTO("edu@test.com", "Edu", "123", "52998224725",
                        UserRole.STUDY, null, "google-token")));

        assertEquals("Conta Google já vinculada a outro usuário", ex.getMessage());
        verify(repository, never()).save(any(User.class));
        verifyNoInteractions(producer);
    }

    @Test
    void shouldRejectSignupWithInvalidGoogleToken() {
        doReturn(null).when(service).verifyToken("bad-token");
        when(repository.findAnyByEmail("edu@test.com")).thenReturn(Optional.empty());
        when(repository.existsByCpf("52998224725")).thenReturn(false);

        CustomExceptions.InvalidGmailTokenException ex = assertThrows(CustomExceptions.InvalidGmailTokenException.class,
                () -> service.save(new RegisterRequestDTO("edu@test.com", "Edu", "123", "52998224725",
                        UserRole.STUDY, null, "bad-token")));

        assertEquals("Token do Google inválido", ex.getMessage());
        verify(repository, never()).save(any(User.class));
        verifyNoInteractions(producer);
    }

    @Test
    void shouldRejectSignupWithUnverifiedGoogleEmail() {
        GoogleIdToken.Payload payload = payload("g-sub", "edu@test.com");
        payload.setEmailVerified(false);
        doReturn(payload).when(service).verifyToken("google-token");
        when(repository.findAnyByEmail("edu@test.com")).thenReturn(Optional.empty());
        when(repository.existsByCpf("52998224725")).thenReturn(false);

        CustomExceptions.InvalidGmailTokenException ex = assertThrows(CustomExceptions.InvalidGmailTokenException.class,
                () -> service.save(new RegisterRequestDTO("edu@test.com", "Edu", "123", "52998224725",
                        UserRole.STUDY, null, "google-token")));

        assertEquals("Token do Google inválido", ex.getMessage());
        verify(repository, never()).save(any(User.class));
        verifyNoInteractions(producer);
    }

    @Test
    void shouldRejectSignupWithGoogleEmailMismatch() {
        doReturn(payload("g-sub", "outro@test.com")).when(service).verifyToken("google-token");
        when(repository.findAnyByEmail("edu@test.com")).thenReturn(Optional.empty());
        when(repository.existsByCpf("52998224725")).thenReturn(false);

        CustomExceptions.BadRequestException ex = assertThrows(CustomExceptions.BadRequestException.class,
                () -> service.save(new RegisterRequestDTO("edu@test.com", "Edu", "123", "52998224725",
                        UserRole.STUDY, null, "google-token")));

        assertEquals("Use a conta Google com o mesmo e-mail informado no cadastro.", ex.getMessage());
        verify(repository, never()).save(any(User.class));
        verifyNoInteractions(producer);
    }

    private User localUser(String email, String password, UserRole role) {
        User user = new User("Edu", email, password, List.of(role));
        user.setId(UUID.randomUUID());
        user.setStatus(UserStatus.OK);
        return user;
    }

    private User linkedUser(String accountEmail, String googleSub, String googleEmail, UserRole role) {
        User user = new User("Edu", accountEmail, "encoded", List.of(role));
        user.setId(UUID.randomUUID());
        user.setStatus(UserStatus.OK);
        user.setGoogleSub(googleSub);
        user.setGoogleEmail(googleEmail);
        return user;
    }

    private GoogleIdToken.Payload payload(String sub, String email) {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject(sub);
        payload.setEmail(email);
        payload.setEmailVerified(true);
        payload.set("name", "Edu");
        return payload;
    }
}
