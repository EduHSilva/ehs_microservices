package com.edu.silva.users.unit.controllers;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.edu.silva.common.enums.AppScope;
import com.edu.silva.common.DefaultResponse;
import com.edu.silva.users.controllers.AuthController;
import com.edu.silva.users.domain.dtos.requests.AuthRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ChangePasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.GoogleLinkRequestDTO;
import com.edu.silva.users.domain.dtos.requests.RegisterRequestDTO;
import com.edu.silva.users.domain.dtos.responses.LoginResponseDTO;
import com.edu.silva.users.domain.dtos.responses.UserResponseDTO;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.users.infra.security.TokenService;
import com.edu.silva.users.services.UserService;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private RestTestClient client;
    private AuthController controller;

    @Mock
    private UserService userService;

    @Mock
    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        controller = new AuthController(userService, tokenService);
        client = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("ContentType", "application/json")
                .build();
    }

    @Test
    void shouldLogin() {
        AuthRequestDTO request = new AuthRequestDTO("test@email.com", "password123", null, AppScope.FINANCES, null);
        LoginResponseDTO login = new LoginResponseDTO(
                UUID.randomUUID(), "tester", "test@email.com", new Date(), "fake-jwt-token",
                List.of("FINANCES"), List.of("FINANCES"));

        when(userService.login(any(AuthRequestDTO.class))).thenReturn(Optional.of(login));

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Autenticação realizada com sucesso")
                .jsonPath("$.data.email").isEqualTo("test@email.com")
                .jsonPath("$.data.token").isEqualTo("fake-jwt-token");
    }

    @Test
    void shouldInvalidLogin() {
        AuthRequestDTO request = new AuthRequestDTO("test@email.com", "password123", null, AppScope.FINANCES, null);

        when(userService.login(any(AuthRequestDTO.class)))
                .thenThrow(new BadCredentialsException("E-mail/CPF ou senha inválidos"));

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.message").isEqualTo("E-mail/CPF ou senha inválidos")
                .jsonPath("$.data").doesNotExist();
    }

    @Test
    void shouldAcceptLoginWhenAppAccessLinkWasSent() {
        AuthRequestDTO request = new AuthRequestDTO("test@email.com", "password123", null, AppScope.FINANCES, UserRole.FINANCES);

        when(userService.login(any(AuthRequestDTO.class))).thenReturn(Optional.empty());

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isAccepted()
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Se os dados informados estiverem corretos, enviaremos as instruções por e-mail")
                .jsonPath("$.data").doesNotExist();
    }

    @Test
    void shouldForbidLoginToAdminApp() {
        AuthRequestDTO request = new AuthRequestDTO("test@email.com", "password123", null, AppScope.ADMIN, null);

        when(userService.login(any(AuthRequestDTO.class)))
                .thenThrow(new CustomExceptions.AppAccessDeniedException("ADMIN"));

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Usuário não possui acesso à aplicação ADMIN");
    }

    @Test
    void shouldAcceptRegistrationWithGenericResponse() {
        RegisterRequestDTO requestDTO = new RegisterRequestDTO(
                "admin@gmail.com", RandomStringUtils.random(10),
                RandomStringUtils.random(10), "52998224725", UserRole.BUDGETS, null);

        client.post()
                .uri("/auth/register")
                .body(requestDTO)
                .exchange()
                .expectStatus().isAccepted()
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Se os dados informados estiverem corretos, você receberá as instruções por e-mail. "
                                + "Se já possui conta, faça login para solicitar o novo acesso")
                .jsonPath("$.data").doesNotExist();

        verify(userService).save(any(RegisterRequestDTO.class));
    }

    @Test
    void shouldRejectRegistrationWithoutCpf() {
        client.post()
                .uri("/auth/register")
                .body(new RegisterRequestDTO(
                        "admin@gmail.com", "Eduardo", "senha123", null, UserRole.BUDGETS, null))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Informe o CPF");

        org.mockito.Mockito.verifyNoInteractions(userService);
    }

    @Test
    void shouldReturnPtBrValidationMessageWithoutEnglishFieldPrefix() {
        client.post()
                .uri("/auth/register")
                .body(new RegisterRequestDTO(
                        "not-an-email", "Eduardo", "senha123", "52998224725", UserRole.BUDGETS, null))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Informe um e-mail válido");

        org.mockito.Mockito.verifyNoInteractions(userService);
    }

    @Test
    void shouldReturnGoogleLinkRequiredConflictWithCode() {
        AuthRequestDTO request = new AuthRequestDTO(null, null, "google-token", AppScope.FINANCES, null);
        when(userService.login(any(AuthRequestDTO.class)))
                .thenThrow(new CustomExceptions.GoogleLinkRequiredException());

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Já existe uma conta com este e-mail. Confirme sua senha para vincular o Google e entrar.")
                .jsonPath("$.data.code").isEqualTo("GOOGLE_LINK_REQUIRED");
    }

    @Test
    void shouldReturnPtBrBadRequestWhenCredentialsAreMissing() {
        AuthRequestDTO request = new AuthRequestDTO("user@email.com", null, null, AppScope.FINANCES, null);
        when(userService.login(any(AuthRequestDTO.class)))
                .thenThrow(new CustomExceptions.BadRequestException("Informe a senha"));

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Informe a senha");
    }

    @Test
    void shouldRejectRegistrationWithInvalidCpf() {
        RegisterRequestDTO requestDTO = new RegisterRequestDTO(
                "admin@gmail.com", "Eduardo", "senha123", "11111111111", UserRole.BUDGETS, null);
        org.mockito.Mockito.doThrow(new CustomExceptions.BadRequestException(
                        "CPF inválido: informe 11 dígitos válidos"))
                .when(userService).save(any(RegisterRequestDTO.class));

        client.post()
                .uri("/auth/register")
                .body(requestDTO)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("CPF inválido: informe 11 dígitos válidos");
    }

    @Test
    void shouldReturnConflictWhenCpfIsDuplicated() {
        RegisterRequestDTO requestDTO = new RegisterRequestDTO(
                "admin@gmail.com", "Eduardo", "senha123", "52998224725", UserRole.BUDGETS, null);
        org.mockito.Mockito.doThrow(new CustomExceptions.ConflictException("CPF já cadastrado"))
                .when(userService).save(any(RegisterRequestDTO.class));

        client.post()
                .uri("/auth/register")
                .body(requestDTO)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("CPF já cadastrado");
    }

    @Test
    void shouldRejectGoogleLoginWhenAccountIsNotLinked() {
        AuthRequestDTO request = new AuthRequestDTO(null, null, "google-token", AppScope.FINANCES, null);
        when(userService.login(any(AuthRequestDTO.class)))
                .thenThrow(new CustomExceptions.GoogleAccountNotLinkedException());

        client.post()
                .uri("/auth/login")
                .body(request)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.");
    }

    @Test
    void shouldLinkGoogleAccount() {
        UUID id = UUID.randomUUID();
        DecodedJWT jwt = mock(DecodedJWT.class);
        when(jwt.getSubject()).thenReturn(id.toString());
        when(tokenService.verify("current-token")).thenReturn(jwt);

        client.post()
                .uri("/auth/google/link")
                .header("Authorization", "Bearer current-token")
                .body(new GoogleLinkRequestDTO("google-token"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Conta Google vinculada com sucesso");

        verify(userService).linkGoogle(id, new GoogleLinkRequestDTO("google-token"));
    }

    @Test
    void shouldUnlinkGoogleAccount() {
        UUID id = UUID.randomUUID();
        DecodedJWT jwt = mock(DecodedJWT.class);
        when(jwt.getSubject()).thenReturn(id.toString());
        when(tokenService.verify("current-token")).thenReturn(jwt);

        client.delete()
                .uri("/auth/google/unlink")
                .header("Authorization", "Bearer current-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Conta Google desvinculada com sucesso");

        verify(userService).unlinkGoogle(id);
    }

    @Test
    void shouldExposeProfileAndGoogleStateOnMe() {
        UUID id = UUID.randomUUID();
        User user = new User("Edu", "edu@test.com", "encoded", List.of(UserRole.FINANCES));
        user.setId(id);
        user.setCpf("52998224725");
        user.setGoogleSub("g-sub");
        user.setGoogleEmail("google@test.com");
        DecodedJWT jwt = mock(DecodedJWT.class);
        when(tokenService.verify("current-token")).thenReturn(jwt);
        when(jwt.getSubject()).thenReturn(id.toString());
        when(jwt.getAudience()).thenReturn(List.of("FINANCES"));
        when(tokenService.generateToken(eq(user), eq(AppScope.FINANCES))).thenReturn("fresh-token");

        ResponseEntity<DefaultResponse<LoginResponseDTO>> response = controller.me(user, "Bearer current-token");
        LoginResponseDTO data = response.getBody().getData();

        assertEquals("52998224725", data.cpf());
        assertTrue(data.googleLinked());
        assertEquals("google@test.com", data.googleEmail());
        assertEquals("fresh-token", data.token());
    }

    @Test
    void shouldAcceptPasswordForgotWithGenericResponse() {
        client.post()
                .uri("/auth/password/forgot")
                .body(new com.edu.silva.users.domain.dtos.requests.ForgotPasswordRequestDTO("user@email.com"))
                .exchange()
                .expectStatus().isAccepted()
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Se os dados informados estiverem corretos, enviaremos as instruções por e-mail");

        org.mockito.Mockito.verify(userService)
                .forgotPassword(any(com.edu.silva.users.domain.dtos.requests.ForgotPasswordRequestDTO.class));
    }

    @Test
    void shouldChangePasswordReturningFreshToken() {
        UUID id = UUID.randomUUID();
        DecodedJWT jwt = mock(DecodedJWT.class);
        when(jwt.getSubject()).thenReturn(id.toString());
        when(jwt.getAudience()).thenReturn(List.of("ADMIN"));
        when(tokenService.verify("current-token")).thenReturn(jwt);
        when(userService.changePassword(any(UUID.class), any(AppScope.class), any(ChangePasswordRequestDTO.class)))
                .thenReturn(new LoginResponseDTO(id, "tester", "test@email.com", null, "fresh-token",
                        List.of("ADMIN"), List.of("ADMIN")));

        client.put()
                .uri("/auth/password")
                .header("Authorization", "Bearer current-token")
                .body(new ChangePasswordRequestDTO("senhaAtual1", "novaSenha123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.token").isEqualTo("fresh-token");

        org.mockito.Mockito.verify(userService).changePassword(
                id, AppScope.ADMIN, new ChangePasswordRequestDTO("senhaAtual1", "novaSenha123"));
    }

    @Test
    void shouldReturnBadRequestWhenCurrentPasswordIsWrong() {
        UUID id = UUID.randomUUID();
        DecodedJWT jwt = mock(DecodedJWT.class);
        when(jwt.getSubject()).thenReturn(id.toString());
        when(jwt.getAudience()).thenReturn(List.of("ADMIN"));
        when(tokenService.verify("current-token")).thenReturn(jwt);
        when(userService.changePassword(any(UUID.class), any(AppScope.class), any(ChangePasswordRequestDTO.class)))
                .thenThrow(new CustomExceptions.InvalidPasswordException("Senha atual incorreta"));

        client.put()
                .uri("/auth/password")
                .header("Authorization", "Bearer current-token")
                .body(new ChangePasswordRequestDTO("errada", "novaSenha123"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Senha atual incorreta");
    }

    @Test
    void shouldConfirmAppAccess() {
        client.post()
                .uri("/auth/apps/confirm")
                .body(new com.edu.silva.users.domain.dtos.requests.ConfirmTokenRequestDTO("token"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo(
                        "Acesso à aplicação confirmado. Faça login novamente para obter um novo token");

        org.mockito.Mockito.verify(userService)
                .confirmAppAccess(any(com.edu.silva.users.domain.dtos.requests.ConfirmTokenRequestDTO.class));
    }
}