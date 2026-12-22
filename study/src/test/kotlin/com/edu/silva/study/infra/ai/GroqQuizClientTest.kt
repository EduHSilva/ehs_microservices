package com.edu.silva.study.infra.ai

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.web.client.RestClientResponseException
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList

class GroqQuizClientTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String?>,
        val body: String
    )

    private companion object {
        val mapper = ObjectMapper()
    }

    private fun modelOf(request: CapturedRequest): String =
        mapper.readTree(request.body).path("model").asText()

    private var server: HttpServer? = null
    private var baseUrl: String = ""
    private val requests = CopyOnWriteArrayList<CapturedRequest>()

    @AfterEach
    fun tearDown() {
        server?.stop(0)
        server = null
        requests.clear()
    }

    private fun startServer(responder: (CapturedRequest) -> Pair<Int, String>) {
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        httpServer.createContext("/") { exchange ->
            try {
                val body = String(
                    exchange.requestBody.use { it.readAllBytes() },
                    StandardCharsets.UTF_8
                )
                val headers = exchange.requestHeaders.entries.associate { entry ->
                    entry.key.lowercase() to entry.value.firstOrNull()
                }
                val captured = CapturedRequest(
                    method = exchange.requestMethod,
                    path = exchange.requestURI.path,
                    headers = headers,
                    body = body
                )
                requests.add(captured)
                val (status, responseBody) = responder(captured)
                respondJson(exchange, responseBody, status)
            } finally {
                exchange.close()
            }
        }
        httpServer.start()
        server = httpServer
        baseUrl = "http://127.0.0.1:${httpServer.address.port}"
    }

    private fun respondJson(exchange: HttpExchange, body: String, status: Int) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        if (bytes.isEmpty()) {
            exchange.sendResponseHeaders(status, -1)
        } else {
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun contentResponse(content: String): String =
        mapper.writeValueAsString(
            mapOf("choices" to listOf(mapOf("message" to mapOf("content" to content))))
        )

    private fun errorResponse(): String =
        """{"error":{"message":"provider error"}}"""

    private fun client(
        apiKey: String = "secret-key",
        model: String = "primary-model",
        fallbackModel: String = "fallback-model",
        url: String = baseUrl
    ): GroqQuizClient {
        val target = if (url.isBlank()) "http://127.0.0.1:1" else url
        return GroqQuizClient(apiKey, target, model, fallbackModel, mapper)
    }

    @Test
    fun `isConfigured reflects api key presence`() {
        assertThat(client(apiKey = "secret-key").isConfigured()).isTrue()
        assertThat(client(apiKey = "").isConfigured()).isFalse()
        assertThat(client(apiKey = "   ").isConfigured()).isFalse()
    }

    @Test
    fun `generate fails fast when provider is not configured`() {
        val notConfigured = client(apiKey = "")

        assertThatThrownBy { notConfigured.generate("prompt") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI provider is not configured (GROQ_API_KEY missing)")

        val blankKey = client(apiKey = "   ")
        assertThatThrownBy { blankKey.generate("prompt") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI provider is not configured (GROQ_API_KEY missing)")
        assertThat(requests).isEmpty()
    }

    @Test
    fun `generate returns trimmed content from primary model and sends expected request`() {
        startServer { _ ->
            200 to contentResponse("  {\"title\":\"Quiz\"}  ")
        }
        val groq = client(url = "$baseUrl/", model = "primary-model", fallbackModel = "fallback-model")
        val prompt = "Gere perguntas sobre fotossíntese"

        val result = groq.generate(prompt)

        assertThat(result).isEqualTo("{\"title\":\"Quiz\"}")
        assertThat(requests).hasSize(1)
        val request = requests[0]
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo("/chat/completions")
        assertThat(request.headers["authorization"]).isEqualTo("Bearer secret-key")
        assertThat(request.headers["content-type"]).startsWith("application/json")

        val payload = mapper.readTree(request.body)
        assertThat(payload.path("model").asText()).isEqualTo("primary-model")
        assertThat(payload.path("temperature").asDouble()).isEqualTo(0.4)
        assertThat(payload.path("max_completion_tokens").asInt()).isEqualTo(1800)
        val messages = payload.path("messages")
        assertThat(messages.size()).isEqualTo(2)
        assertThat(messages.path(0).path("role").asText()).isEqualTo("system")
        assertThat(messages.path(0).path("content").asText()).contains("valid JSON")
        assertThat(messages.path(1).path("role").asText()).isEqualTo("user")
        assertThat(messages.path(1).path("content").asText()).isEqualTo(prompt)
    }

    @Test
    fun `generate retries with fallback model when primary returns server error`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 500 to errorResponse()
                "fallback-model" -> 200 to contentResponse("resposta-fallback")
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val result = groq.generate("prompt")

        assertThat(result).isEqualTo("resposta-fallback")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
        assertThat(requests.map { it.headers["authorization"] }).containsOnly("Bearer secret-key")
        assertThat(requests.map { it.path }).containsOnly("/chat/completions")
    }

    @Test
    fun `generate retries with fallback model when primary returns too many requests`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 429 to errorResponse()
                "fallback-model" -> 200 to contentResponse("ok-after-429")
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val result = groq.generate("prompt")

        assertThat(result).isEqualTo("ok-after-429")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
    }

    @Test
    fun `generate does not retry fallback when primary returns client error`() {
        startServer { _ ->
            400 to errorResponse()
        }
        val groq = client()

        val error = catchThrowable { groq.generate("prompt") }

        assertThat(error).isInstanceOf(RestClientResponseException::class.java)
        assertThat((error as RestClientResponseException).statusCode.value()).isEqualTo(400)
        assertThat(requests).hasSize(1)
        assertThat(modelOf(requests[0])).isEqualTo("primary-model")
    }

    @Test
    fun `generate does not retry fallback when primary returns unauthorized`() {
        startServer { _ ->
            401 to errorResponse()
        }
        val groq = client()

        val error = catchThrowable { groq.generate("prompt") }

        assertThat(error).isInstanceOf(RestClientResponseException::class.java)
        assertThat((error as RestClientResponseException).statusCode.value()).isEqualTo(401)
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `generate does not retry fallback when fallback model is blank`() {
        startServer { _ ->
            500 to errorResponse()
        }
        val groq = client(fallbackModel = "   ")

        val error = catchThrowable { groq.generate("prompt") }

        assertThat(error).isInstanceOf(RestClientResponseException::class.java)
        assertThat((error as RestClientResponseException).statusCode.value()).isEqualTo(500)
        assertThat(requests).hasSize(1)
        assertThat(modelOf(requests[0])).isEqualTo("primary-model")
    }

    @Test
    fun `generate does not retry fallback when fallback model equals primary model`() {
        startServer { _ ->
            500 to errorResponse()
        }
        val groq = client(model = "same-model", fallbackModel = "same-model")

        val error = catchThrowable { groq.generate("prompt") }

        assertThat(error).isInstanceOf(RestClientResponseException::class.java)
        assertThat(requests).hasSize(1)
        assertThat(modelOf(requests[0])).isEqualTo("same-model")
    }

    @Test
    fun `generate retries fallback when primary content is blank`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 200 to contentResponse("   ")
                "fallback-model" -> 200 to contentResponse("conteudo-valido")
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val result = groq.generate("prompt")

        assertThat(result).isEqualTo("conteudo-valido")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
    }

    @Test
    fun `generate retries fallback when primary response has no choices`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 200 to """{"choices":[]}"""
                "fallback-model" -> 200 to contentResponse("conteudo-fallback")
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val result = groq.generate("prompt")

        assertThat(result).isEqualTo("conteudo-fallback")
        assertThat(requests).hasSize(2)
    }

    @Test
    fun `generate retries fallback when primary response is invalid json`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 200 to "not-json"
                "fallback-model" -> 200 to contentResponse("conteudo-apos-json-invalido")
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val result = groq.generate("prompt")

        assertThat(result).isEqualTo("conteudo-apos-json-invalido")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
    }

    @Test
    fun `generate throws when fallback also returns client error`() {
        startServer { request ->
            when (modelOf(request)) {
                "primary-model" -> 500 to errorResponse()
                else -> 400 to errorResponse()
            }
        }
        val groq = client()

        val error = catchThrowable { groq.generate("prompt") }

        assertThat(error).isInstanceOf(RestClientResponseException::class.java)
        assertThat((error as RestClientResponseException).statusCode.value()).isEqualTo(400)
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
    }

    @Test
    fun `generate throws when both models return blank content`() {
        startServer { _ ->
            200 to contentResponse("   ")
        }
        val groq = client()

        assertThatThrownBy { groq.generate("prompt") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI provider returned an empty response")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { modelOf(it) }).containsExactly("primary-model", "fallback-model")
    }
}
