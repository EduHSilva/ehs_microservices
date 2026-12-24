package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.responses.StudyCreditConfirmResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsFeaturesDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.domain.dto.responses.StudyFeatureUsageDTO
import com.edu.silva.study.infra.config.InternalTokenFilter
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.infra.exceptions.PlanLimitExceededException
import com.edu.silva.study.infra.exceptions.UpstreamGatewayException
import com.edu.silva.study.infra.exceptions.UpstreamUnavailableException
import com.edu.silva.study.services.StudyCreditsService
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.util.UUID

class StudyCreditsControllersTest {

    private lateinit var creditsService: StudyCreditsService
    private lateinit var mockMvc: MockMvc
    private val objectMapper = ObjectMapper()

    @BeforeEach
    fun setUp() {
        creditsService = Mockito.mock(StudyCreditsService::class.java)
        val builder = MockMvcBuilders.standaloneSetup(
            StudyCreditsController(creditsService),
            InternalStudyCreditsController(creditsService)
        )
        builder.setControllerAdvice(GlobalExceptionsHandler())
        builder.addFilters<org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder>(
            InternalTokenFilter("test-internal-token")
        )
        mockMvc = builder.build()
    }

    @Test
    fun `get credits returns summary envelope`() {
        val summary = StudyCreditsSummaryDTO(
            month = "2026-01",
            timeZone = "America/Sao_Paulo",
            admin = false,
            features = StudyCreditsFeaturesDTO(
                abntReview = StudyFeatureUsageDTO(1, 1),
                simulation = StudyFeatureUsageDTO(0, 1)
            ),
            creditsBalance = 2,
            creditPriceCents = 500
        )
        Mockito.`when`(creditsService.getSummary()).thenReturn(summary)

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/credits"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value("Credits retrieved successfully"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.month").value("2026-01"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.timeZone").value("America/Sao_Paulo"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.admin").value(false))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.features.abntReview.used").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.features.abntReview.limit").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.features.simulation.used").value(0))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.features.simulation.limit").value(1))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.creditsBalance").value(2))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.creditPriceCents").value(500))
    }

    @Test
    fun `post credit purchase returns payment link response`() {
        val paymentId = UUID.randomUUID()
        val response = StudyCreditPurchaseResponseDTO(
            paymentId = paymentId,
            url = "https://checkout.stripe.com/c/pay/plink_1",
            amountCents = 500,
            currency = "BRL",
            status = "PENDING"
        )
        Mockito.`when`(creditsService.createPurchase(any())).thenReturn(response)

        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/credits/purchase")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"returnUrl":"https://app.example.com/credits"}""")
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value("Credit purchase created successfully"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.paymentId").value(paymentId.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.url").value("https://checkout.stripe.com/c/pay/plink_1"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.amountCents").value(500))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.currency").value("BRL"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.status").value("PENDING"))
    }

    @Test
    fun `post credit purchase maps upstream failures to 503 and 502`() {
        Mockito.`when`(creditsService.createPurchase(any()))
            .thenThrow(UpstreamUnavailableException())
        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/credits/purchase")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isServiceUnavailable)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value("Serviço de pagamentos indisponível"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data").doesNotExist())

        Mockito.reset(creditsService)
        Mockito.`when`(creditsService.createPurchase(any()))
            .thenThrow(UpstreamGatewayException())
        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/credits/purchase")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadGateway)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value("Falha ao criar cobrança no provedor de pagamentos"))
    }

    @Test
    fun `plan limit exceeded returns 402 with contract body`() {
        val handler = GlobalExceptionsHandler()
        val response = handler.handlePlanLimitExceeded(
            PlanLimitExceededException(
                feature = "simulation",
                limit = 1,
                current = 1,
                message = "Limite gratuito mensal de 1 simulado(s) atingido. Compre um crédito avulso para continuar."
            )
        )

        org.assertj.core.api.Assertions.assertThat(response.statusCode.value()).isEqualTo(402)
        val body = response.body!!
        org.assertj.core.api.Assertions.assertThat(body.code).isEqualTo("PLAN_LIMIT_EXCEEDED")
        org.assertj.core.api.Assertions.assertThat(body.feature).isEqualTo("simulation")
        org.assertj.core.api.Assertions.assertThat(body.limit).isEqualTo(1)
        org.assertj.core.api.Assertions.assertThat(body.current).isEqualTo(1)
    }

    @Test
    fun `internal confirm requires token and returns raw response`() {
        val purchaseId = UUID.randomUUID()
        Mockito.`when`(creditsService.confirmPurchase(any())).thenReturn(
            StudyCreditConfirmResponseDTO(purchaseId, credited = true, creditsBalance = 1)
        )
        val body = objectMapper.writeValueAsString(
            mapOf(
                "purchaseId" to purchaseId.toString(),
                "userId" to UUID.randomUUID().toString(),
                "amountCents" to 500,
                "currency" to "BRL"
            )
        )

        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/internal/study/credits/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message").value("Acesso interno não autorizado"))
        Mockito.verifyNoInteractions(creditsService)

        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/internal/study/credits/confirm")
                .header("X-Internal-Token", "test-internal-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk)
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.purchaseId").value(purchaseId.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.credited").value(true))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.creditsBalance").value(1))
    }

    @Test
    fun `internal confirm rejects wrong token`() {
        mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/internal/study/credits/confirm")
                .header("X-Internal-Token", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
        )
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden)
        Mockito.verifyNoInteractions(creditsService)
    }
}
