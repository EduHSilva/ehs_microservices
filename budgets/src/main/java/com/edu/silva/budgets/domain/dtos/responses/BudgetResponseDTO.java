package com.edu.silva.budgets.domain.dtos.responses;

import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Item;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.FinanceSyncStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BudgetResponseDTO {
    private UUID id;
    private String title;
    private String description;
    private String terms;
    private BudgetStatus status;
    private String observations;
    private int validate;
    private Date createdDate;
    private String clientName;
    private String client;
    private UUID approvalToken;
    private Instant approvalTokenExpiresAt;
    private List<ItemDTO> items = new ArrayList<>();
    private double total;
    @Schema(description = "URL do Stripe Checkout/Payment Link gerado para o orçamento.")
    private String paymentUrl;
    @Schema(description = "Status do pagamento do orçamento.")
    private PaymentStatus paymentStatus = PaymentStatus.NONE;
    @Schema(description = "ID do payment link no serviço de pagamentos/Stripe.")
    private String paymentLinkId;
    @Schema(description = "Valor total cobrado em centavos, incluindo a taxa estimada de cartão quando aplicável.")
    private Long paymentAmountCents;
    @Schema(description = "Valor base do orçamento em centavos, sem taxa.")
    private Long paymentBaseAmountCents;
    @Schema(description = "Parcela da taxa Stripe estimada em centavos.")
    private Long paymentFeeAmountCents;
    @Schema(description = "Instante do pagamento confirmado.")
    private Instant paidAt;
    @Schema(description = "Status da sincronização da receita paga com o Finanças.")
    private FinanceSyncStatus financeSyncStatus = FinanceSyncStatus.NONE;
    @Schema(description = "ID da transação de entrada criada no Finanças.")
    private UUID financeTransactionId;
    @Schema(description = "Instante da sincronização com o Finanças.")
    private Instant financeSyncedAt;
    @Schema(description = "Último erro de sincronização com o Finanças, quando houver.")
    private String financeSyncError;

    public BudgetResponseDTO(Budget budget) {
        this.id = budget.getId();
        this.title = budget.getTitle();
        this.description = budget.getDescription();
        this.terms = budget.getTerms();
        this.status = budget.getStatus();
        this.observations = budget.getObservations();
        this.validate = budget.getValidate();
        this.createdDate = budget.getCreatedDate();
        this.approvalToken = budget.getApprovalToken();
        this.approvalTokenExpiresAt = budget.getApprovalTokenExpiresAt();
        this.paymentUrl = budget.getPaymentUrl();
        this.paymentStatus = budget.getPaymentStatus() == null
                ? PaymentStatus.NONE : budget.getPaymentStatus();
        this.paymentLinkId = budget.getPaymentLinkId();
        this.paymentAmountCents = budget.getPaymentAmountCents();
        this.paymentBaseAmountCents = budget.getPaymentBaseAmountCents();
        this.paymentFeeAmountCents = budget.getPaymentFeeAmountCents() == null
                ? 0L : budget.getPaymentFeeAmountCents();
        this.paidAt = budget.getPaidAt();
        this.financeSyncStatus = budget.getFinanceSyncStatus() == null
                ? FinanceSyncStatus.NONE : budget.getFinanceSyncStatus();
        this.financeTransactionId = budget.getFinanceTransactionId();
        this.financeSyncedAt = budget.getFinanceSyncedAt();
        this.financeSyncError = budget.getFinanceSyncError();

        if (budget.getClient() != null) {
            this.clientName = budget.getClient().getName();
            this.client = budget.getClient().getId() == null ? null : budget.getClient().getId().toString();
        }

        this.items = new ArrayList<>();
        this.total = 0;
        if (budget.getItems() != null) {
            for (Item item : budget.getItems()) {
                ItemDTO iDTO = new ItemDTO(item);
                this.items.add(iDTO);
                this.total += iDTO.getSubTotal();
            }
        }
    }
}
