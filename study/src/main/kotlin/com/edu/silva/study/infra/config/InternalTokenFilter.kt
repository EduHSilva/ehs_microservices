package com.edu.silva.study.infra.config

import jakarta.servlet.FilterChain
import jakarta.servlet.ServletException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Exige X-Internal-Token (comparação em tempo constante) nas rotas internas (/internal).
 * Falha fechada quando o token não está configurado no serviço.
 */
@Component
class InternalTokenFilter(
    @Value("\${study.internal-token:}") private val internalToken: String
) : OncePerRequestFilter() {

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        val path = request.requestURI
        return !(path == "/internal" || path.startsWith("/internal/"))
    }

    @Throws(ServletException::class, IOException::class)
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val provided = request.getHeader(INTERNAL_TOKEN_HEADER)
        val expected = internalToken
        if (expected.isBlank() || provided == null ||
            !MessageDigest.isEqual(
                expected.toByteArray(StandardCharsets.UTF_8),
                provided.toByteArray(StandardCharsets.UTF_8)
            )
        ) {
            response.status = HttpServletResponse.SC_FORBIDDEN
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.characterEncoding = StandardCharsets.UTF_8.name()
            response.writer.write("{\"message\":\"Acesso interno não autorizado\"}")
            return
        }
        filterChain.doFilter(request, response)
    }

    companion object {
        const val INTERNAL_TOKEN_HEADER = "X-Internal-Token"
    }
}
