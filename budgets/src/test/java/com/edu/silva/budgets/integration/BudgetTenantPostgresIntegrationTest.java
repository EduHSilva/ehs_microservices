package com.edu.silva.budgets.integration;

import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.ClientResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardKanbanResponseDTO;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.ClientStatus;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.services.BudgetService;
import com.edu.silva.budgets.services.ClientService;
import com.edu.silva.budgets.services.DashboardService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class BudgetTenantPostgresIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("budgets")
            .withUsername("postgres")
            .withPassword("postgres");

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.baseline-on-migrate", () -> "false");
    }

    @Autowired
    private ClientService clientService;

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID userA;
    private UUID userB;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE item, budgets, clients CASCADE");
        userA = UUID.randomUUID();
        userB = UUID.randomUUID();
        UserContext.setUser(userA);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldRunCrudIsolateTenantsAndSoftDeleteClients() {
        ClientResponseDTO created = clientService.save(new NewClientRequestDTO(
                "cliente-a@example.com", "Cliente A", "(11) 99999-0001", "Observação A"));

        assertThat(created.getId()).isNotNull();
        assertThat(created.getStatus()).isEqualTo(ClientStatus.NEW);

        ClientResponseDTO updated = clientService.update(created.getId(), new UpdateClientRequestDTO(
                "Cliente A atualizado", "cliente-a@example.com", "(11) 99999-0002", "Atualizado", ClientStatus.WORKING));
        assertThat(updated.getName()).isEqualTo("Cliente A atualizado");
        assertThat(updated.getStatus()).isEqualTo(ClientStatus.WORKING);

        assertThat(clientService.findAll(0, 10, "atualizado", "working").getContent())
                .extracting(ClientResponseDTO::getId)
                .containsExactly(created.getId());

        UserContext.setUser(userB);
        assertThat(clientService.findAll(0, 10, null, null).getTotalElements()).isZero();
        assertThatThrownBy(() -> clientService.findById(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThatThrownBy(() -> clientService.update(created.getId(), new UpdateClientRequestDTO(
                "Invasão", "invasao@example.com", null, null, ClientStatus.DONE)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThatThrownBy(() -> clientService.delete(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM clients WHERE id = ?", String.class, created.getId()))
                .isEqualTo("WORKING");

        UserContext.setUser(userA);
        assertThat(clientService.findById(created.getId()).getStatus()).isEqualTo(ClientStatus.WORKING);

        clientService.delete(created.getId());

        assertThatThrownBy(() -> clientService.findById(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThat(clientService.findAll(0, 10, null, null).getTotalElements()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM clients WHERE id = ?", String.class, created.getId()))
                .isEqualTo("DELETED");
        assertThat(jdbc.queryForObject(
                "SELECT user_id FROM clients WHERE id = ?", UUID.class, created.getId()))
                .isEqualTo(userA);
    }

    @Test
    void shouldRunBudgetCrudValidateOwnershipAndSoftDelete() {
        UUID clientA = createClient("Cliente Orçamento");
        BudgetResponseDTO created = budgetService.save(new NewBudgetRequestDTO(
                "Reforma cozinha",
                clientA,
                15,
                "Reforma completa",
                List.of(new ItemDTO(null, "Armário", "MDF", 2, 500.0, 0)),
                "50% entrada",
                "Cliente prefere início em janeiro"));

        assertThat(created.getStatus()).isEqualTo(BudgetStatus.DRAFT);
        assertThat(created.getTotal()).isEqualTo(1000.0);
        assertThat(created.getApprovalToken()).isNotNull();
        assertThat(created.getApprovalTokenExpiresAt()).isNotNull();
        assertThat(created.getItems()).hasSize(1);

        BudgetResponseDTO updated = budgetService.update(created.getId(), new UpdateBudgetRequestDTO(
                "Reforma cozinha e sala",
                "Descrição atualizada",
                20,
                List.of(new ItemDTO(created.getItems().getFirst().getId(), "Armário", "MDF", 3, 500.0, 0)),
                "Novos termos",
                "Nova observação",
                BudgetStatus.WAITING,
                null));

        assertThat(updated.getTitle()).isEqualTo("Reforma cozinha e sala");
        assertThat(updated.getStatus()).isEqualTo(BudgetStatus.WAITING);
        assertThat(updated.getTotal()).isEqualTo(1500.0);
        assertThat(updated.getItems()).hasSize(1);

        UserContext.setUser(userB);
        assertThat(budgetService.findAll(0, 10, null, null, null).getTotalElements()).isZero();
        assertThatThrownBy(() -> budgetService.findById(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThatThrownBy(() -> budgetService.update(created.getId(), new UpdateBudgetRequestDTO(
                "Invasão", null, 10, List.of(), null, null, BudgetStatus.CANCEL, null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThatThrownBy(() -> budgetService.save(new NewBudgetRequestDTO(
                "Orçamento com cliente alheio", clientA, 10, "x",
                List.of(new ItemDTO(null, "Item", null, 1, 10.0, 0)), null, null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThatThrownBy(() -> budgetService.delete(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM budgets WHERE id = ?", String.class, created.getId()))
                .isEqualTo("WAITING");

        UserContext.setUser(userA);
        assertThat(budgetService.findById(created.getId()).getStatus()).isEqualTo(BudgetStatus.WAITING);

        budgetService.delete(created.getId());

        assertThatThrownBy(() -> budgetService.findById(created.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        assertThat(budgetService.findAll(0, 10, null, null, null).getTotalElements()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM budgets WHERE id = ?", String.class, created.getId()))
                .isEqualTo("DELETED");
        assertThat(jdbc.queryForObject(
                "SELECT user_id FROM budgets WHERE id = ?", UUID.class, created.getId()))
                .isEqualTo(userA);
    }

    @Test
    void shouldMoveKanbanOnlyThroughAllowedTransitionsAndRespectTenantOrdering() {
        UUID clientA = createClient("Cliente Kanban");
        BudgetResponseDTO first = budgetService.save(new NewBudgetRequestDTO(
                "Primeiro", clientA, 10, "Primeiro",
                List.of(new ItemDTO(null, "Item", null, 1, 100.0, 0)), null, null));
        BudgetResponseDTO second = budgetService.save(new NewBudgetRequestDTO(
                "Segundo", clientA, 10, "Segundo",
                List.of(new ItemDTO(null, "Item", null, 1, 200.0, 0)), null, null));

        sendAndApprove(first);
        sendAndApprove(second);

        updateStatusAndOrder(first, BudgetStatus.WORKING, 0);
        updateStatusAndOrder(second, BudgetStatus.WORKING, 1);

        DashboardKanbanResponseDTO working = dashboardService.getDataKanban();
        assertThat(working.getWorking())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Primeiro", "Segundo");

        updateStatusAndOrder(second, BudgetStatus.WORKING, 0);

        DashboardKanbanResponseDTO reordered = dashboardService.getDataKanban();
        assertThat(reordered.getWorking())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Segundo", "Primeiro");

        assertThatThrownBy(() -> updateStatusAndOrder(first, BudgetStatus.APPROVED, 0))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class);

        UserContext.setUser(userB);
        DashboardKanbanResponseDTO tenantB = dashboardService.getDataKanban();
        assertThat(tenantB.getNews()).isEmpty();
        assertThat(tenantB.getWorking()).isEmpty();
        assertThat(tenantB.getDone()).isEmpty();
    }

    private UUID createClient(String name) {
        return clientService.save(new NewClientRequestDTO(
                name.toLowerCase().replace(" ", "-") + "@example.com", name, "(11) 99999-0000", null)).getId();
    }

    private void sendAndApprove(BudgetResponseDTO budget) {
        BudgetResponseDTO sent = budgetService.update(budget.getId(), new UpdateBudgetRequestDTO(
                budget.getTitle(), budget.getDescription(), budget.getValidate(),
                budget.getItems(), budget.getTerms(), budget.getObservations(),
                BudgetStatus.WAITING, null));
        BudgetResponseDTO approved = budgetService.decideByApprovalToken(sent.getApprovalToken(), BudgetStatus.APPROVED);
        assertThat(approved.getStatus()).isEqualTo(BudgetStatus.APPROVED);
    }

    private void updateStatusAndOrder(BudgetResponseDTO budget, BudgetStatus status, Integer order) {
        BudgetResponseDTO current = budgetService.findById(budget.getId());
        BudgetResponseDTO result = budgetService.update(budget.getId(), new UpdateBudgetRequestDTO(
                current.getTitle(), current.getDescription(), current.getValidate(),
                current.getItems(), current.getTerms(), current.getObservations(),
                status, order));
        assertThat(result.getStatus()).isEqualTo(status);
    }
}
