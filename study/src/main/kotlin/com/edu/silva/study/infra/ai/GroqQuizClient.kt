package com.edu.silva.study.infra.ai

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException

@Component
class GroqQuizClient(
    @param:Value("\${assistant.groq.api-key:}") private val apiKey: String,
    @param:Value("\${assistant.groq.base-url:https://api.groq.com/openai/v1}") private val baseUrl: String,
    @param:Value("\${assistant.groq.model:openai/gpt-oss-120b}") private val model: String,
    @param:Value("\${assistant.groq.fallback-model:openai/gpt-oss-20b}") private val fallbackModel: String,
    private val mapper: ObjectMapper
) {
    private val client = RestClient.builder()
        .baseUrl(baseUrl.trimEnd('/'))
        .requestFactory(SimpleClientHttpRequestFactory().apply {
            setConnectTimeout(10_000)
            setReadTimeout(60_000)
        })
        .build()
    private val log = LoggerFactory.getLogger(javaClass)

    fun isConfigured(): Boolean = apiKey.isNotBlank()

    fun generate(prompt: String): String {
        if (!isConfigured()) throw InvalidRequestException("AI provider is not configured (GROQ_API_KEY missing)")
        return try {
            call(model, prompt)
        } catch (ex: Exception) {
            val retryable = ex !is RestClientResponseException ||
                ex.statusCode.value() == 429 ||
                ex.statusCode.is5xxServerError
            if (retryable && fallbackModel.isNotBlank() && fallbackModel != model) {
                log.warn("Primary model failed, trying fallback: {}", ex.message)
                call(fallbackModel, prompt)
            } else throw ex
        }
    }

    private fun call(modelName: String, prompt: String): String {
        val payload = mapOf(
            "model" to modelName,
            "temperature" to 0.4,
            "max_completion_tokens" to 1800,
            "messages" to listOf(
                mapOf("role" to "system", "content" to "You generate study quizzes. Answer ONLY with valid JSON. No markdown fences, no extra text."),
                mapOf("role" to "user", "content" to prompt)
            )
        )
        val response = client.post()
            .uri("/chat/completions")
            .contentType(MediaType.APPLICATION_JSON)
            .header("Authorization", "Bearer $apiKey")
            .body(payload)
            .retrieve()
            .body(String::class.java)
            ?: throw InvalidRequestException("AI provider returned an empty response")

        val node = mapper.readTree(response)
        val content = node.path("choices").path(0).path("message").path("content").asText("").trim()
        if (content.isBlank()) throw InvalidRequestException("AI provider returned an empty response")
        return content
    }
}
