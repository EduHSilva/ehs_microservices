package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.requests.InternalPaymentStatusRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import lombok.NonNull;
import org.springframework.data.domain.Page;

import java.util.UUID;

public interface BudgetService {
    BudgetResponseDTO save(NewBudgetRequestDTO request);
    void delete(UUID id);
    Page<@NonNull BudgetResponseDTO> findAll(int page, int size, String title, String status, String paymentStatus);
    BudgetResponseDTO findById(UUID id);
    BudgetResponseDTO update(UUID id, UpdateBudgetRequestDTO request);

    /** Busca pública pelo token de aprovação, sem contexto de usuário. */
    BudgetResponseDTO findByApprovalToken(UUID token);

    /** Aprova ou recusa o orçamento pelo token público. */
    BudgetResponseDTO decideByApprovalToken(UUID token, BudgetStatus decision);

    /** Gera um novo token/expiração para o link público, invalidando o anterior. */
    BudgetResponseDTO regenerateApprovalToken(UUID id);

    /** Gera (ou reutiliza) o link de pagamento Stripe do orçamento do usuário autenticado. */
    BudgetResponseDTO createPaymentLink(UUID id);

    /** Callback interno do serviço payments para atualizar o status de pagamento. */
    void updatePaymentStatus(InternalPaymentStatusRequestDTO request);

    /** Tenta novamente sincronizar um orçamento pago com o Finanças. */
    BudgetResponseDTO retryFinanceSync(UUID id);
}
