package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.StudyCreditConfirmRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.domain.entities.Simulation
import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.infra.ai.GroqQuizClient
import com.edu.silva.study.infra.config.StudyCreditsProperties
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.ConflictException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.infra.exceptions.PlanLimitExceededException
import com.edu.silva.study.infra.review.AbntAnalyzer
import com.edu.silva.study.infra.review.DocumentTextExtractor
import com.edu.silva.study.repositories.FolderRepository
import com.edu.silva.study.repositories.NotesRepository
import com.edu.silva.study.repositories.SimulationAttemptRepository
import com.edu.silva.study.repositories.SimulationRepository
import com.edu.silva.study.repositories.StudyCreditLedgerRepository
import com.edu.silva.study.services.impl.ReviewServiceImpl
import com.edu.silva.study.services.impl.SimulationServiceImpl
import com.edu.silva.study.services.impl.StudyCreditsServiceImpl
import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class MutableClock(private var current: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)
    override fun instant(): Instant = current
    fun set(instant: Instant) {
        current = instant
    }
}

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(
    StudyCreditsServiceImpl::class,
    StudyCreditsStore::class,
    StudyCreditsProperties::class,
    StudyCreditsStoreIntegrationTest.TestConfig::class
)
class StudyCreditsStoreIntegrationTest {

    @TestConfiguration
    class TestConfig {
        @Bean
        fun clock(): MutableClock = MutableClock(Instant.parse("2026-01-15T12:00:00Z"))

        @Bean
        fun paymentsClient(): PaymentsClient = Mockito.mock(PaymentsClient::class.java)
    }

    @Autowired
    private lateinit var creditsService: StudyCreditsService

    @Autowired
    private lateinit var clock: MutableClock

    @Autowired
    private lateinit var properties: StudyCreditsProperties

    @Autowired
    private lateinit var paymentsClient: PaymentsClient

    @Autowired
    private lateinit var ledgerRepository: StudyCreditLedgerRepository

    private lateinit var userId: UUID

    @BeforeEach
    fun setUp() {
        userId = UUID.randomUUID()
        clock.set(Instant.parse("2026-01-15T12:00:00Z"))
        Mockito.reset(paymentsClient)
        UserContext.setUser(userId)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
    }

    private fun confirm(
        user: UUID = userId,
        purchaseId: UUID = UUID.randomUUID(),
        amountCents: Long = 500,
        currency: String? = "BRL"
    ) = creditsService.confirmPurchase(
        StudyCreditConfirmRequestDTO(
            purchaseId = purchaseId,
            userId = user,
            amountCents = amountCents,
            currency = currency,
            paidAt = "2026-01-15T12:00:00Z"
        )
    )

    private fun summary() = creditsService.getSummary()

    @Test
    fun `free quota allows one use per feature per month and blocks second without credit`() {
        assertThat(creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "ok" }).isEqualTo("ok")
        assertThat(summary().features.abntReview.used).isEqualTo(1)
        assertThat(summary().features.abntReview.limit).isEqualTo(1)

        var executed = false
        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) {
                executed = true
                "should not run"
            }
        }.isInstanceOf(PlanLimitExceededException::class.java)
            .satisfies({
                val ex = it as PlanLimitExceededException
                assertThat(ex.feature).isEqualTo("abntReview")
                assertThat(ex.limit).isEqualTo(1)
                assertThat(ex.current).isEqualTo(1)
            })
        assertThat(executed).isFalse()
        assertThat(summary().features.abntReview.used).isEqualTo(1)

        assertThat(creditsService.withCredit(StudyCreditFeature.SIMULATION) { "sim" }).isEqualTo("sim")
        assertThat(summary().features.simulation.used).isEqualTo(1)
        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.SIMULATION) { "blocked" }
        }.isInstanceOf(PlanLimitExceededException::class.java)
    }

    @Test
    fun `month rollover resets free quota`() {
        creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "jan" }
        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "jan2" }
        }.isInstanceOf(PlanLimitExceededException::class.java)
        assertThat(summary().month).isEqualTo("2026-01")

        // 2026-02-01 00:30 em America/Sao_Paulo (UTC-3) = 2026-02-01T03:30Z
        clock.set(Instant.parse("2026-02-01T03:30:00Z"))

        assertThat(summary().month).isEqualTo("2026-02")
        assertThat(summary().features.abntReview.used).isEqualTo(0)
        assertThat(creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "fev" }).isEqualTo("fev")
    }

    @Test
    fun `month uses America Sao Paulo timezone at boundary`() {
        // 2026-02-01T01:00Z ainda é 2026-01-31 22:00 em America/Sao_Paulo
        clock.set(Instant.parse("2026-02-01T01:00:00Z"))
        assertThat(summary().month).isEqualTo("2026-01")
        assertThat(summary().timeZone).isEqualTo("America/Sao_Paulo")
    }

    @Test
    fun `failed action releases quota and does not increment usage`() {
        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.SIMULATION) {
                throw InvalidRequestException("falha")
            }
        }.isInstanceOf(InvalidRequestException::class.java)

        val afterFailure = summary()
        assertThat(afterFailure.features.simulation.used).isEqualTo(0)
        assertThat(afterFailure.creditsBalance).isEqualTo(0)

        assertThat(creditsService.withCredit(StudyCreditFeature.SIMULATION) { "ok" }).isEqualTo("ok")
        assertThat(summary().features.simulation.used).isEqualTo(1)
    }

    @Test
    fun `credit is consumed on success and released on action failure`() {
        creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "quota" }
        confirm()

        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) {
                throw IllegalStateException("falha na análise")
            }
        }.isInstanceOf(IllegalStateException::class.java)

        // crédito estornado
        assertThat(summary().creditsBalance).isEqualTo(1)
        assertThat(summary().features.abntReview.used).isEqualTo(1)

        assertThat(creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "pago" }).isEqualTo("pago")
        assertThat(summary().creditsBalance).isEqualTo(0)
        assertThat(summary().features.abntReview.used).isEqualTo(1)

        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "sem credito" }
        }.isInstanceOf(PlanLimitExceededException::class.java)
    }

    @Test
    fun `single credit is shared between abnt review and simulation`() {
        creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "review quota" }
        creditsService.withCredit(StudyCreditFeature.SIMULATION) { "sim quota" }
        confirm()

        assertThat(creditsService.withCredit(StudyCreditFeature.SIMULATION) { "sim pago" })
            .isEqualTo("sim pago")
        assertThat(summary().creditsBalance).isEqualTo(0)

        assertThatThrownBy {
            creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "review pago" }
        }.isInstanceOf(PlanLimitExceededException::class.java)
    }

    @Test
    fun `admin bypasses quotas and credits without consuming them`() {
        UserContext.setUser(userId, true)

        repeat(3) { assertThat(creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { it }).isEqualTo(it) }
        repeat(3) { assertThat(creditsService.withCredit(StudyCreditFeature.SIMULATION) { it }).isEqualTo(it) }

        val s = summary()
        assertThat(s.admin).isTrue()
        assertThat(s.features.abntReview.used).isZero()
        assertThat(s.features.simulation.used).isZero()
        assertThat(s.creditsBalance).isZero()
    }

    @Test
    fun `summary exposes month admin features balance and price`() {
        val s = summary()
        assertThat(s.month).isEqualTo("2026-01")
        assertThat(s.admin).isFalse()
        assertThat(s.features.abntReview.limit).isEqualTo(1)
        assertThat(s.features.simulation.limit).isEqualTo(1)
        assertThat(s.features.abntReview.used).isZero()
        assertThat(s.features.simulation.used).isZero()
        assertThat(s.creditsBalance).isZero()
        assertThat(s.creditPriceCents).isEqualTo(500)
        assertThat(properties.creditPriceCents).isEqualTo(500)
    }

    @Test
    fun `confirm purchase credits once idempotently and validates amount currency and owner`() {
        val purchaseId = UUID.randomUUID()

        val first = confirm(purchaseId = purchaseId)
        assertThat(first.credited).isTrue()
        assertThat(first.creditsBalance).isEqualTo(1)
        assertThat(first.purchaseId).isEqualTo(purchaseId)

        val second = confirm(purchaseId = purchaseId)
        assertThat(second.credited).isFalse()
        assertThat(second.creditsBalance).isEqualTo(1)
        assertThat(summary().creditsBalance).isEqualTo(1)
        assertThat(ledgerRepository.findByPurchaseId(purchaseId)).isPresent()
        assertThat(ledgerRepository.findAll().count { it.purchaseId == purchaseId }).isEqualTo(1)

        assertThatThrownBy { confirm(amountCents = 499) }
            .isInstanceOf(InvalidRequestException::class.java)
        assertThatThrownBy { confirm(currency = "USD") }
            .isInstanceOf(InvalidRequestException::class.java)
        assertThat(summary().creditsBalance).isEqualTo(1)

        val otherUser = UUID.randomUUID()
        assertThatThrownBy { confirm(user = otherUser, purchaseId = purchaseId) }
            .isInstanceOf(ConflictException::class.java)
        assertThat(summary().creditsBalance).isEqualTo(1)
    }

    @Test
    fun `purchase delegates to payments client and validates return url`() {
        val paymentId = UUID.randomUUID()
        val expected = StudyCreditPurchaseResponseDTO(
            paymentId = paymentId,
            url = "https://checkout.stripe.com/c/pay/plink_1",
            amountCents = 500,
            currency = "BRL",
            status = "PENDING"
        )
        Mockito.`when`(
            paymentsClient.createCreditPurchase(userId, "https://app.example.com/study/credits")
        ).thenReturn(expected)

        val result = creditsService.createPurchase(
            com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO(
                returnUrl = "https://app.example.com/study/credits"
            )
        )

        assertThat(result).isEqualTo(expected)
        Mockito.verify(paymentsClient)
            .createCreditPurchase(userId, "https://app.example.com/study/credits")

        assertThatThrownBy {
            creditsService.createPurchase(
                com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO(
                    returnUrl = "ftp://invalid"
                )
            )
        }.isInstanceOf(InvalidRequestException::class.java)
        Mockito.verifyNoMoreInteractions(paymentsClient)
    }

    @Test
    fun `analyze and analyze-url share the same abnt review quota`() {
        val extractor = Mockito.mock(DocumentTextExtractor::class.java)
        val analyzer = Mockito.mock(AbntAnalyzer::class.java)
        val report = ReviewReportResponseDTO(
            documentTitle = "Título",
            fileName = "doc.pdf",
            wordCount = 10,
            characterCount = 50,
            excerpt = "trecho",
            abntChecks = emptyList(),
            references = emptyList(),
            suggestions = emptyList()
        )
        val reviewService = ReviewServiceImpl(extractor, analyzer, creditsService)
        Mockito.`when`(extractor.extract("doc.pdf", "conteudo".toByteArray())).thenReturn("texto")
        Mockito.`when`(analyzer.analyze("texto", "doc.pdf")).thenReturn(report)

        val first = reviewService.analyzeFile("doc.pdf", "conteudo".toByteArray())
        assertThat(first).isSameAs(report)

        assertThatThrownBy { reviewService.analyzeUrl("https://example.com/doc.pdf") }
            .isInstanceOf(PlanLimitExceededException::class.java)
        Mockito.verify(extractor, Mockito.never()).extractUrl(Mockito.anyString())
        Mockito.verify(analyzer, Mockito.times(1)).analyze("texto", "doc.pdf")
    }

    @Test
    fun `failed review extraction does not consume quota`() {
        val extractor = Mockito.mock(DocumentTextExtractor::class.java)
        val analyzer = Mockito.mock(AbntAnalyzer::class.java)
        val report = ReviewReportResponseDTO(
            documentTitle = "Título",
            fileName = "doc.pdf",
            wordCount = 10,
            characterCount = 50,
            excerpt = "trecho",
            abntChecks = emptyList(),
            references = emptyList(),
            suggestions = emptyList()
        )
        val reviewService = ReviewServiceImpl(extractor, analyzer, creditsService)
        Mockito.`when`(extractor.extractUrl("https://example.com/doc.pdf")).thenReturn("   ")
        Mockito.`when`(extractor.extract("doc.pdf", "conteudo".toByteArray())).thenReturn("texto")
        Mockito.`when`(analyzer.analyze("texto", "doc.pdf")).thenReturn(report)

        assertThatThrownBy { reviewService.analyzeUrl("https://example.com/doc.pdf") }
            .isInstanceOf(InvalidRequestException::class.java)
        assertThat(summary().features.abntReview.used).isEqualTo(0)

        assertThat(reviewService.analyzeFile("doc.pdf", "conteudo".toByteArray())).isSameAs(report)
        assertThat(summary().features.abntReview.used).isEqualTo(1)
    }

    @Test
    fun `simulation generation blocked by quota does not call ai and failure does not consume`() {
        val noteId = UUID.randomUUID()
        val note = Notes(id = noteId, title = "Nota", content = "Conteúdo de biologia", userId = userId)
        val notesRepository = Mockito.mock(NotesRepository::class.java)
        val simulationRepository = Mockito.mock(SimulationRepository::class.java)
        val attemptRepository = Mockito.mock(SimulationAttemptRepository::class.java)
        val groq = Mockito.mock(GroqQuizClient::class.java)
        val quizJson = """
            {"title":"Simulado","questions":[{
              "prompt":"Qual?",
              "options":["A","B","C","D"],
              "correctIndex":0,
              "explanation":"Porque sim"
            }]}
        """.trimIndent()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(userId, setOf(noteId)))
            .thenReturn(listOf(note))
        Mockito.`when`(simulationRepository.saveAndFlush(Mockito.any(Simulation::class.java)))
            .thenAnswer { invocation ->
                val simulation = invocation.arguments[0] as Simulation
                if (simulation.id == null) simulation.id = UUID.randomUUID()
                simulation
            }
        Mockito.`when`(groq.generate(Mockito.anyString()))
            .thenThrow(RuntimeException("Groq indisponível"))
            .thenReturn(quizJson)
        val service = SimulationServiceImpl(
            notesRepository,
            Mockito.mock(FolderRepository::class.java),
            simulationRepository,
            attemptRepository,
            groq,
            ObjectMapper(),
            creditsService
        )
        val request = SimulationGenerateRequestDTO(noteIds = listOf(noteId))

        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(RuntimeException::class.java)
            .hasMessage("Groq indisponível")
        assertThat(summary().features.simulation.used).isEqualTo(0)

        val generated = service.generate(request)
        assertThat(generated.id).isNotNull
        assertThat(summary().features.simulation.used).isEqualTo(1)

        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(PlanLimitExceededException::class.java)
        Mockito.verify(groq, Mockito.times(2)).generate(Mockito.anyString())
    }

    @Test
    fun `concurrent actions respect quota and credit without exceeding limits`() {
        // esgota a cota de ABNT e adiciona 1 crédito
        creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) { "quota" }
        confirm()

        val pool = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val successes = AtomicInteger()
        val blocked = AtomicInteger()
        val executed = AtomicInteger()

        try {
            val futures = (1..2).map {
                pool.submit {
                    UserContext.setUser(userId)
                    try {
                        ready.countDown()
                        start.await(5, TimeUnit.SECONDS)
                        creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) {
                            executed.incrementAndGet()
                            Thread.sleep(80)
                            "ok"
                        }
                        successes.incrementAndGet()
                    } catch (e: PlanLimitExceededException) {
                        blocked.incrementAndGet()
                    } finally {
                        UserContext.clear()
                    }
                }
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue()
            start.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        assertThat(successes.get()).isEqualTo(1)
        assertThat(blocked.get()).isEqualTo(1)
        assertThat(executed.get()).isEqualTo(1)
        assertThat(summary().creditsBalance).isEqualTo(0)
        assertThat(summary().features.abntReview.used).isEqualTo(1)
    }

    @Test
    fun `concurrent first uses of the month allow only one free use`() {
        val pool = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val successes = AtomicInteger()
        val blocked = AtomicInteger()
        val executed = AtomicInteger()

        try {
            val futures = (1..2).map {
                pool.submit {
                    UserContext.setUser(userId)
                    try {
                        ready.countDown()
                        start.await(5, TimeUnit.SECONDS)
                        creditsService.withCredit(StudyCreditFeature.SIMULATION) {
                            executed.incrementAndGet()
                            Thread.sleep(50)
                            "ok"
                        }
                        successes.incrementAndGet()
                    } catch (e: PlanLimitExceededException) {
                        blocked.incrementAndGet()
                    } finally {
                        UserContext.clear()
                    }
                }
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue()
            start.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        assertThat(successes.get()).isEqualTo(1)
        assertThat(blocked.get()).isEqualTo(1)
        assertThat(executed.get()).isEqualTo(1)
        assertThat(summary().features.simulation.used).isEqualTo(1)
    }
}
