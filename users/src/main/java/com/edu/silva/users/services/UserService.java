package com.edu.silva.users.services;

import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.dtos.requests.AppAccessRequestDTO;
import com.edu.silva.users.domain.dtos.requests.AuthRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ChangePasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ConfirmTokenRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ForgotPasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.GoogleLinkRequestDTO;
import com.edu.silva.users.domain.dtos.requests.RegisterRequestDTO;
import com.edu.silva.users.domain.dtos.requests.ResetPasswordRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateUserRequestDTO;
import com.edu.silva.users.domain.dtos.responses.LoginResponseDTO;
import com.edu.silva.users.domain.dtos.responses.InternalUserProfileDTO;
import com.edu.silva.users.domain.dtos.responses.InternalUserSessionDTO;
import com.edu.silva.users.domain.dtos.responses.UserResponseDTO;
import com.edu.silva.users.domain.dtos.responses.UserStatsResponseDTO;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import lombok.NonNull;
import org.springframework.data.domain.Page;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserService {
    void save(RegisterRequestDTO request);

    void delete(UUID id);

    Page<@NonNull UserResponseDTO> findAll(int page, int size);

    Page<@NonNull UserResponseDTO> search(String q, UserStatus status, UserRole role, int page, int size, String sort, String direction);

    String exportCsv(String q, UserStatus status, UserRole role);

    UserStatsResponseDTO stats(LocalDate from, LocalDate to, String interval);

    UserResponseDTO findById(UUID id);

    List<InternalUserProfileDTO> findInternalProfiles(List<UUID> ids);

    Optional<InternalUserProfileDTO> findInternalProfileByEmail(String email);

    List<InternalUserProfileDTO> findInternalProfilesByRole(UserRole role);

    Optional<InternalUserSessionDTO> findInternalSession(UUID id);

    UserResponseDTO update(UUID id, UpdateUserRequestDTO request);

    UserResponseDTO addRoles(UUID id, List<UserRole> roles);

    UserResponseDTO updateStatus(UUID id, UserStatus status);

    void resendConfirmation(UUID id);

    void invalidateSessions(UUID id);

    UserResponseDTO confirm(UUID id);

    void requestAppAccess(AppAccessRequestDTO dto);

    void confirmAppAccess(ConfirmTokenRequestDTO dto);

    void forgotPassword(ForgotPasswordRequestDTO dto);

    void resetPassword(ResetPasswordRequestDTO dto);

    LoginResponseDTO changePassword(UUID id, AppScope app, ChangePasswordRequestDTO dto);

    /**
     * Vincula uma conta Google à conta autenticada, identificando-a pelo claim
     * {@code sub} do ID token (não pelo e-mail).
     */
    void linkGoogle(UUID userId, GoogleLinkRequestDTO dto);

    /** Desvincula a conta Google do usuário autenticado (idempotente). */
    void unlinkGoogle(UUID userId);

    /**
     * Autentica por senha ou Google e emite o token da aplicação. Retorna
     * vazio quando nenhum token é emitido porque um e-mail de vínculo de
     * acesso foi enviado (a conta existe, mas não possui a role solicitada).
     */
    Optional<LoginResponseDTO> login(AuthRequestDTO dto);
}
