package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.infra.config.StudyCreditsProperties
import com.edu.silva.study.infra.exceptions.UpstreamGatewayException
import com.edu.silva.study.infra.exceptions.UpstreamUnavailableException
import com.edu.silva.study.services.PaymentsClient
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID

/**
 * Cliente interno do study para o payments.
 * Nunca registra em log token, URL de pagamento ou corpo de resposta.
 */
@Component
class HttpPaymentsClient(
    private val objectMapper: ObjectMapper,
    private val properties: StudyCreditsProperties
) : PaymentsClient {

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    override fun createCreditPurchase(userId: UUID, returnUrl: String?): StudyCreditPurchaseResponseDTO {
        val token = properties.internalToken
        if (token.isBlank()) {
            throw UpstreamUnavailableException()
        }
        val baseUrl = normalizeBaseUrl(properties.paymentsServiceUrl)
        val payload = linkedMapOf<String, Any>("userId" to userId.toString())
        if (returnUrl != null) {
            payload["returnUrl"] = returnUrl
        }
        try {
            val body = objectMapper.writeValueAsString(payload)
            val request = HttpRequest.newBuilder(URI.create("$baseUrl/internal/study/credit-purchases"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header(INTERNAL_TOKEN_HEADER, token)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            val status = response.statusCode()
            if (status in 200..299) {
                return parseResponse(response.body())
            }
            if (status == 502) {
                throw UpstreamGatewayException()
            }
            throw UpstreamUnavailableException()
        } catch (e: UpstreamGatewayException) {
            throw e
        } catch (e: UpstreamUnavailableException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw UpstreamUnavailableException()
        } catch (e: IOException) {
            throw UpstreamUnavailableException()
        } catch (e: IllegalArgumentException) {
            throw UpstreamUnavailableException()
        }
    }

    private fun parseResponse(body: String?): StudyCreditPurchaseResponseDTO {
        try {
            val node = objectMapper.readTree(body ?: "")
            val idText = node.path("id").asText("").trim()
            val url = node.path("url").asText("").trim()
            val amountCents = node.path("amountCents").asLong(-1)
            val currency = node.path("currency").asText("").trim()
            val status = node.path("status").asText("").trim()
            val paymentId = UUID.fromString(idText)
            if (url.isBlank() || amountCents <= 0 || currency.isBlank() || status.isBlank()) {
                throw UpstreamGatewayException()
            }
            return StudyCreditPurchaseResponseDTO(
                paymentId = paymentId,
                url = url,
                amountCents = amountCents,
                currency = currency,
                status = status
            )
        } catch (e: UpstreamGatewayException) {
            throw e
        } catch (e: Exception) {
            throw UpstreamGatewayException()
        }
    }

    private fun normalizeBaseUrl(value: String): String {
        val trimmed = value.trim().ifBlank { "http://localhost:8282" }
        return trimmed.trimEnd('/')
    }

    companion object {
        const val INTERNAL_TOKEN_HEADER = "X-Internal-Token"
    }
}
