package com.edu.silva.users.controllers;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.dtos.requests.AppAccessRequestDTO;
import com.edu.silva.users.domain.dtos.requests.AuthRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ChangePasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ConfirmTokenRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ForgotPasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.GoogleLinkRequestDTO;
import com.edu.silva.users.domain.dtos.requests.RegisterRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ResetPasswordRequestDTO;
import com.edu.silva.users.domain.dtos.responses.LoginResponseDTO;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.security.TokenService;
import com.edu.silva.users.services.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.UUID;

@Tag(name = "Auth", description = "Fluxos de autenticação, cadastro e senha")
@RestController
@RequestMapping("auth")
public class AuthController {

    /**
     * Mensagem genérica usada em fluxos públicos para não revelar se um e-mail
     * está cadastrado.
     */
    private static final String GENERIC_EMAIL_MESSAGE =
            "Se os dados informados estiverem corretos, enviaremos as instruções por e-mail";

    /**
     * Contas existentes não recebem e-mail no cadastro: o vínculo da nova role
     * parte do login.
     */
    private static final String REGISTER_MESSAGE =
            "Se os dados informados estiverem corretos, você receberá as instruções por e-mail. "
                    + "Se já possui conta, faça login para solicitar o novo acesso";

    private static final String BEARER_PREFIX = "Bearer ";

    private final UserService service;
    private final TokenService tokenService;

    public AuthController(UserService service, TokenService tokenService) {
        this.service = service;
        this.tokenService = tokenService;
    }

    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            summary = "Usuário atual",
            description = "Retorna o usuário autenticado com um token de sessão renovado "
                    + "(expiração deslizante). Os clientes devem persistir o token retornado e "
                    + "só descartá-lo após um 401.")
    @GetMapping("me")
    public ResponseEntity<DefaultResponse<LoginResponseDTO>> me(
            @AuthenticationPrincipal User user,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        DecodedJWT jwt = verifyToken(authorization);
        LoginResponseDTO loginResponseDTO = LoginResponseDTO.of(
                user, tokenService.generateToken(user, resolveApp(jwt)));
        return ResponseEntity.ok(new DefaultResponse<>("Autenticação realizada com sucesso", loginResponseDTO));
    }

    @Operation(
            summary = "Cadastra um novo usuário",
            description = "Autocadastro público. Exige CPF válido (400) e não permite role ADMIN. O CPF repetido é "
                    + "verificado antes do retorno genérico de e-mail existente (409 CPF já cadastrado, inclusive quando "
                    + "o e-mail também já existe). E-mail já cadastrado com CPF livre retorna a mesma resposta genérica "
                    + "202 sem enviar novo e-mail. tokenGmail opcional exige token válido com email_verified=true, "
                    + "e-mail do Google igual ao e-mail informado no cadastro e sub ainda não vinculado (400/409). "
                    + "O usuário nasce como WAITING_CONFIRMATION."
    )
    @ApiResponse(responseCode = "202", description = "Requisição aceita com mensagem genérica (não revela se o e-mail existe)")
    @ApiResponse(responseCode = "400", description = "Payload inválido, CPF inválido, role ADMIN não permitida, token do Google inválido ou e-mail do Google divergente")
    @ApiResponse(responseCode = "409", description = "CPF já cadastrado ou conta Google já vinculada")
    @PostMapping("register")
    ResponseEntity<@NonNull DefaultResponse<Void>> save(@RequestBody @Valid RegisterRequestDTO dto) {
        service.save(dto);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new DefaultResponse<>(REGISTER_MESSAGE));
    }

    @Operation(summary = "Solicita acesso a uma aplicação para conta existente")
    @ApiResponse(responseCode = "202", description = "Requisição aceita")
    @PostMapping("apps/request")
    ResponseEntity<@NonNull DefaultResponse<Void>> requestAppAccess(@RequestBody @Valid AppAccessRequestDTO dto) {
        service.requestAppAccess(dto);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new DefaultResponse<>(GENERIC_EMAIL_MESSAGE));
    }

    @Operation(summary = "Confirma o acesso à aplicação com o token enviado por e-mail")
    @PostMapping("apps/confirm")
    ResponseEntity<@NonNull DefaultResponse<Void>> confirmAppAccess(@RequestBody @Valid ConfirmTokenRequestDTO dto) {
        service.confirmAppAccess(dto);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Acesso à aplicação confirmado. Faça login novamente para obter um novo token"));
    }

    @Operation(summary = "Inicia o fluxo de redefinição de senha")
    @ApiResponse(responseCode = "202", description = "Requisição aceita")
    @PostMapping("password/forgot")
    ResponseEntity<@NonNull DefaultResponse<Void>> forgotPassword(@RequestBody @Valid ForgotPasswordRequestDTO dto) {
        service.forgotPassword(dto);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new DefaultResponse<>(GENERIC_EMAIL_MESSAGE));
    }

    @Operation(
            summary = "Redefine a senha usando o token enviado por e-mail",
            description = "Redefine a senha com token de uso único. A nova senha deve ser diferente da atual (400).")
    @PostMapping("password/reset")
    ResponseEntity<@NonNull DefaultResponse<Void>> resetPassword(@RequestBody @Valid ResetPasswordRequestDTO dto) {
        service.resetPassword(dto);
        return ResponseEntity.ok(new DefaultResponse<>("Senha alterada com sucesso"));
    }

    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Altera a senha do usuário autenticado")
    @PutMapping("password")
    public ResponseEntity<DefaultResponse<LoginResponseDTO>> changePassword(
            @RequestBody @Valid ChangePasswordRequestDTO dto,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        DecodedJWT jwt = verifyToken(authorization);
        LoginResponseDTO response = service.changePassword(
                UUID.fromString(jwt.getSubject()), resolveApp(jwt), dto);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Senha alterada com sucesso. As demais sessões foram encerradas", response));
    }

    private DecodedJWT verifyToken(String authorization) {
        DecodedJWT jwt = authorization.startsWith(BEARER_PREFIX)
                ? tokenService.verify(authorization.substring(BEARER_PREFIX.length()))
                : null;
        if (jwt == null || jwt.getSubject() == null) {
            throw new CustomExceptions.InvalidTokenException();
        }
        return jwt;
    }

    private AppScope resolveApp(DecodedJWT jwt) {
        if (jwt.getAudience() == null || jwt.getAudience().isEmpty()) {
            throw new CustomExceptions.InvalidTokenException();
        }
        return AppScope.fromName(jwt.getAudience().getFirst())
                .orElseThrow(CustomExceptions.InvalidTokenException::new);
    }

    @Operation(
            summary = "Login",
            description = "Autentica com e-mail/CPF e senha ou com Google ID token e retorna um JWT para o app "
                    + "informado. O campo email aceita e-mail ou CPF (com ou sem máscara); credenciais/identificador "
                    + "inválidos retornam 401. Sem tokenGmail, e-mail/CPF e senha são obrigatórios (400). "
                    + "Google sem vínculo: se o e-mail verificado do Google corresponder a uma conta OK, retorna 409 "
                    + "com data.code=GOOGLE_LINK_REQUIRED para o front confirmar a senha; caso contrário 401. "
                    + "Se tokenGmail vier junto com password, a senha é verificada e o Google é vinculado durante o "
                    + "login antes de seguir o fluxo normal de status/role/app.")
    @ApiResponse(responseCode = "200", description = "Autenticado; retorna JWT com escopo do app")
    @ApiResponse(responseCode = "202", description = "Conta sem a role do app; e-mail de vínculo de acesso enviado (sem token)")
    @ApiResponse(responseCode = "400", description = "Credenciais ausentes, senha errada no vínculo com Google, token do Google inválido ou e-mail do Google divergente")
    @ApiResponse(responseCode = "401", description = "E-mail/CPF ou senha inválidos, ou conta Google não vinculada")
    @ApiResponse(responseCode = "403", description = "Conta inativa, app ADMIN ou role incompatível")
    @ApiResponse(responseCode = "409", description = "GOOGLE_LINK_REQUIRED (data.code) ou conflito de conta Google")
    @PostMapping("login")
    public ResponseEntity<DefaultResponse<LoginResponseDTO>> login(@RequestBody @Valid AuthRequestDTO dto) {
        Optional<LoginResponseDTO> result = service.login(dto);
        if (result.isEmpty()) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(new DefaultResponse<>(GENERIC_EMAIL_MESSAGE));
        }
        return ResponseEntity.ok(new DefaultResponse<>("Autenticação realizada com sucesso", result.get()));
    }

    @SecurityRequirement(name = "bearerAuth")
    @Operation(
            summary = "Vincula uma conta Google",
            description = "Vincula a conta Google (claim sub do ID token) à conta autenticada. Exige token válido "
                    + "com email_verified=true e e-mail do Google igual ao e-mail da conta EHS (mismatch → 400). "
                    + "Reenviar o mesmo Google é idempotente; conflitos de vínculo retornam 409.")
    @PostMapping("google/link")
    public ResponseEntity<DefaultResponse<Void>> linkGoogle(
            @RequestBody @Valid GoogleLinkRequestDTO dto,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        DecodedJWT jwt = verifyToken(authorization);
        service.linkGoogle(UUID.fromString(jwt.getSubject()), dto);
        return ResponseEntity.ok(new DefaultResponse<>("Conta Google vinculada com sucesso"));
    }

    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Desvincula a conta Google", description = "Remove o vínculo Google da conta autenticada. Idempotente; bloqueado quando a conta não tem senha local.")
    @DeleteMapping("google/unlink")
    public ResponseEntity<DefaultResponse<Void>> unlinkGoogle(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        DecodedJWT jwt = verifyToken(authorization);
        service.unlinkGoogle(UUID.fromString(jwt.getSubject()));
        return ResponseEntity.ok(new DefaultResponse<>("Conta Google desvinculada com sucesso"));
    }

    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Invalida todas as sessões", description = "Revoga os tokens ativos do usuário autenticado incrementando a versão do token.")
    @PostMapping("logout-all")
    public ResponseEntity<DefaultResponse<Void>> logoutAll(@AuthenticationPrincipal User user) {
        service.invalidateSessions(user.getId());
        return ResponseEntity.ok(new DefaultResponse<>("Sessões invalidadas com sucesso"));
    }
}
