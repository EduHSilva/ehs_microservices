package com.silva.edu.finances.controllers;

import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.domain.dtos.request.AccountInviteActionRequest;
import com.silva.edu.finances.domain.dtos.request.InviteAccountMemberRequest;
import com.silva.edu.finances.domain.dtos.response.AccountMemberResponse;
import com.silva.edu.finances.domain.dtos.response.AccountMembersResponse;
import com.silva.edu.finances.domain.dtos.response.IncomingAccountInviteResponse;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.AccountMemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountMemberControllerTest {

    @Mock
    private AccountMemberService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new AccountMemberController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private AccountMemberResponse member(UUID id, String status, String token) {
        return new AccountMemberResponse(id, "ACC-1", "membro@example.com", "Membro", UUID.randomUUID(),
                status, LocalDateTime.of(2026, 12, 1, 10, 0), null,
                LocalDateTime.of(2026, 11, 24, 10, 0), token);
    }

    @Test
    void listsMembers() {
        UUID owner = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        AccountMembersResponse response = new AccountMembersResponse("ACC-1", "Conta", owner, "Dono",
                "dono@example.com", List.of(member(memberId, "ACTIVE", null)));
        when(service.list("ACC-1")).thenReturn(response);

        client.get().uri("/accounts/ACC-1/members")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Account members found")
                .jsonPath("$.data.accountName").isEqualTo("Conta")
                .jsonPath("$.data.members[0].email").isEqualTo("membro@example.com");
    }

    @Test
    void invitesMember() {
        UUID id = UUID.randomUUID();
        when(service.invite(eq("ACC-1"), any(InviteAccountMemberRequest.class)))
                .thenReturn(member(id, "PENDING", "token-123"));

        client.post().uri("/accounts/ACC-1/members")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"email":"membro@example.com"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation sent successfully")
                .jsonPath("$.data.status").isEqualTo("PENDING")
                .jsonPath("$.data.token").isEqualTo("token-123");

        ArgumentCaptor<InviteAccountMemberRequest> captor = ArgumentCaptor.forClass(InviteAccountMemberRequest.class);
        verify(service).invite(eq("ACC-1"), captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("membro@example.com");
    }

    @Test
    void rejectsInvalidInviteEmail() {
        client.post().uri("/accounts/ACC-1/members")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"email":"not-an-email"}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).invite(any(), any());
    }

    @Test
    void resendsInvitation() {
        UUID memberId = UUID.randomUUID();
        when(service.resend("ACC-1", memberId)).thenReturn(member(memberId, "PENDING", "new-token"));

        client.post().uri("/accounts/ACC-1/members/{memberId}/resend", memberId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation resent successfully")
                .jsonPath("$.data.token").isEqualTo("new-token");

        verify(service).resend("ACC-1", memberId);
    }

    @Test
    void revokesMember() {
        UUID memberId = UUID.randomUUID();

        client.delete().uri("/accounts/ACC-1/members/{memberId}", memberId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Access revoked successfully");

        verify(service).revoke("ACC-1", memberId);
    }

    @Test
    void listsIncomingInvites() {
        UUID inviteId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        when(service.incoming()).thenReturn(List.of(new IncomingAccountInviteResponse(inviteId, "ACC-1", "Conta",
                owner, "Dono", "dono@example.com", "convidado@example.com",
                LocalDateTime.of(2026, 12, 1, 10, 0))));

        client.get().uri("/account-invites")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Pending invitations found")
                .jsonPath("$.data[0].id").isEqualTo(inviteId.toString())
                .jsonPath("$.data[0].accountName").isEqualTo("Conta");
    }

    @Test
    void acceptsAndDeclinesByToken() {
        client.post().uri("/account-invites/accept")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"token":"abc123"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation accepted successfully");

        client.post().uri("/account-invites/decline")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"token":"abc123"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation declined successfully");

        ArgumentCaptor<AccountInviteActionRequest> captor = ArgumentCaptor.forClass(AccountInviteActionRequest.class);
        verify(service).accept(captor.capture());
        verify(service).decline(any(AccountInviteActionRequest.class));
        assertThat(captor.getValue().token()).isEqualTo("abc123");
    }

    @Test
    void rejectsBlankToken() {
        client.post().uri("/account-invites/accept")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"token":""}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).accept(any());
    }

    @Test
    void acceptsAndDeclinesById() {
        UUID inviteId = UUID.randomUUID();

        client.post().uri("/account-invites/{inviteId}/accept", inviteId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation accepted successfully");

        client.post().uri("/account-invites/{inviteId}/decline", inviteId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invitation declined successfully");

        verify(service).acceptById(inviteId);
        verify(service).declineById(inviteId);
    }

    @Test
    void returns402PlanLimitExceededWhenInvitingMemberOnFreePlan() {
        when(service.invite(eq("ACC-1"), any(InviteAccountMemberRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "memberInvites", 0, null, "Convites disponíveis apenas no plano pago."));

        client.post().uri("/accounts/ACC-1/members")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"email":"membro@example.com"}
                        """)
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("memberInvites")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.current").isEmpty()
                .jsonPath("$.message").isEqualTo("Convites disponíveis apenas no plano pago.");
    }

    @Test
    void returns402PlanLimitExceededWhenResendingInviteOnFreePlan() {
        UUID memberId = UUID.randomUUID();
        when(service.resend("ACC-1", memberId))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "memberInvites", 0, null, "Convites disponíveis apenas no plano pago."));

        client.post().uri("/accounts/ACC-1/members/" + memberId + "/resend")
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("memberInvites")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.current").isEmpty();
    }
}
