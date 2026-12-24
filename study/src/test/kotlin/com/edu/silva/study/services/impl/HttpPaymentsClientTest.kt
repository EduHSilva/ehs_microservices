package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.infra.config.StudyCreditsProperties
import com.edu.silva.study.infra.exceptions.UpstreamGatewayException
import com.edu.silva.study.infra.exceptions.UpstreamUnavailableException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class HttpPaymentsClientTest {

    private val objectMapper = ObjectMapper()
    private lateinit var server: HttpServer
    private val status = AtomicInteger(200)
    private val responseBody = AtomicReference("")
    private val requestPath = AtomicReference<String>()
    private val requestToken = AtomicReference<String>()
    private val requestBody = AtomicReference<String>()
    private val calls = AtomicInteger()

    @BeforeEach
    fun setUp() {
        status.set(200)
        calls.set(0)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            calls.incrementAndGet()
            requestPath.set(exchange.requestURI.path)
            requestToken.set(exchange.requestHeaders.getFirst("X-Internal-Token"))
            requestBody.set(String(exchange.requestBody.readAllBytes(), StandardCharsets.UTF_8))
            val bytes = responseBody.get().toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status.get(), bytes.size.toLong())
            exchange.responseBody.write(bytes)
            exchange.close()
        }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.address.port}"

    private fun properties(baseUrl: String = baseUrl(), token: String = "tok"): StudyCreditsProperties =
        StudyCreditsProperties(
            freeReviewLimit = 1,
            freeSimulationLimit = 1,
            creditPriceCents = 500,
            timeZone = "America/Sao_Paulo",
            paymentsServiceUrl = baseUrl,
            internalToken = token
        )

    @Test
    fun `posts credit purchase to internal payments route and parses response`() {
        val id = UUID.randomUUID()
        responseBody.set(
            """{"id":"$id","url":"https://checkout.stripe.com/c/pay/plink_1","amountCents":500,"currency":"BRL","status":"PENDING"}"""
        )
        val client = HttpPaymentsClient(objectMapper, properties(baseUrl() + "/"))
        val userId = UUID.randomUUID()

        val result = client.createCreditPurchase(userId, "https://app.example.com/return")

        assertThat(result).isEqualTo(
            StudyCreditPurchaseResponseDTO(
                paymentId = id,
                url = "https://checkout.stripe.com/c/pay/plink_1",
                amountCents = 500,
                currency = "BRL",
                status = "PENDING"
            )
        )
        assertThat(calls.get()).isEqualTo(1)
        assertThat(requestPath.get()).isEqualTo("/internal/study/credit-purchases")
        assertThat(requestToken.get()).isEqualTo("tok")
        val body: JsonNode = objectMapper.readTree(requestBody.get())
        assertThat(body.get("userId").asText()).isEqualTo(userId.toString())
        assertThat(body.get("returnUrl").asText()).isEqualTo("https://app.example.com/return")
    }

    @Test
    fun `omits returnUrl when absent`() {
        val id = UUID.randomUUID()
        responseBody.set(
            """{"id":"$id","url":"https://pay.example/1","amountCents":500,"currency":"BRL","status":"PENDING"}"""
        )
        val client = HttpPaymentsClient(objectMapper, properties())

        client.createCreditPurchase(UUID.randomUUID(), null)

        val body = objectMapper.readTree(requestBody.get())
        assertThat(body.has("returnUrl")).isFalse()
    }

    @Test
    fun `maps payments 503 and 500 to upstream unavailable`() {
        for (code in listOf(503, 500, 403, 400)) {
            responseBody.set("""{"message":"indisponível"}""")
            status.set(code)
            val client = HttpPaymentsClient(objectMapper, properties())

            assertThatThrownBy { client.createCreditPurchase(UUID.randomUUID(), null) }
                .describedAs("status $code")
                .isInstanceOf(UpstreamUnavailableException::class.java)
        }
    }

    @Test
    fun `maps payments 502 to upstream gateway failure`() {
        status.set(502)
        responseBody.set("""{"message":"Falha no provedor"}""")
        val client = HttpPaymentsClient(objectMapper, properties())

        assertThatThrownBy { client.createCreditPurchase(UUID.randomUUID(), null) }
            .isInstanceOf(UpstreamGatewayException::class.java)
    }

    @Test
    fun `fails closed when internal token is blank`() {
        val client = HttpPaymentsClient(objectMapper, properties(token = "  "))

        assertThatThrownBy { client.createCreditPurchase(UUID.randomUUID(), null) }
            .isInstanceOf(UpstreamUnavailableException::class.java)
        assertThat(calls.get()).isZero()
    }

    @Test
    fun `maps communication error to upstream unavailable`() {
        val url = baseUrl()
        server.stop(0)
        val client = HttpPaymentsClient(objectMapper, properties(baseUrl = url))
        // recria server para o tearDown não falhar
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()

        assertThatThrownBy { client.createCreditPurchase(UUID.randomUUID(), null) }
            .isInstanceOf(UpstreamUnavailableException::class.java)
    }

    @Test
    fun `maps invalid success response to upstream gateway failure`() {
        status.set(200)
        responseBody.set("""{"message":"sem url"}""")
        val client = HttpPaymentsClient(objectMapper, properties())

        assertThatThrownBy { client.createCreditPurchase(UUID.randomUUID(), null) }
            .isInstanceOf(UpstreamGatewayException::class.java)
    }
}
