package com.edu.silva.study.infra.exceptions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.multipart.MaxUploadSizeExceededException
import java.util.UUID

class GlobalExceptionsHandlerTest {

    private lateinit var handler: GlobalExceptionsHandler

    @BeforeEach
    fun setUp() {
        handler = GlobalExceptionsHandler()
    }

    @Test
    fun `handler is registered as rest controller advice`() {
        assertThat(GlobalExceptionsHandler::class.java.isAnnotationPresent(RestControllerAdvice::class.java))
            .isTrue()
    }

    @Test
    fun `entity not found maps to 404 with exception message`() {
        val id = UUID.randomUUID()

        val response = handler.handleEntityNotFound(EntityNotFoundException("Nota", id))

        assertThat(response.statusCode.value()).isEqualTo(404)
        assertThat(response.body).isNotNull()
        assertThat(response.body!!.message).isEqualTo("Nota não encontrado: $id")
        assertThat(response.body!!.data).isNull()
    }

    @Test
    fun `invalid request maps to 400 with exception message`() {
        val response = handler.handleInvalidRequest(InvalidRequestException("Dados inválidos"))

        assertThat(response.statusCode.value()).isEqualTo(400)
        assertThat(response.body).isNotNull()
        assertThat(response.body!!.message).isEqualTo("Dados inválidos")
        assertThat(response.body!!.data).isNull()
    }

    @Test
    fun `custom exception messages format entity and id`() {
        val entity = EntityNotFoundException("Projeto", 42)

        assertThat(entity.message).isEqualTo("Projeto não encontrado: 42")
        assertThat(entity).isInstanceOf(RuntimeException::class.java)

        val invalid = InvalidRequestException("Campo obrigatório")
        assertThat(invalid.message).isEqualTo("Campo obrigatório")
        assertThat(invalid).isInstanceOf(RuntimeException::class.java)
    }

    @Test
    fun `max upload size maps to 413 with fixed message`() {
        val response = handler.handleMaxUploadSize(MaxUploadSizeExceededException(30L * 1024 * 1024))

        assertThat(response.statusCode.value()).isEqualTo(413)
        assertThat(response.body).isNotNull()
        assertThat(response.body!!.message)
            .isEqualTo("O arquivo passa do limite de 20 MB. Envie um documento menor.")
        assertThat(response.body!!.message).doesNotContain("30")
        assertThat(response.body!!.data).isNull()
    }

    @Test
    fun `unreadable message and invalid arguments map to 400 with generic message`() {
        val notReadable = Mockito.mock(HttpMessageNotReadableException::class.java)
        val invalidArguments = Mockito.mock(MethodArgumentNotValidException::class.java)

        val first = handler.handleBadRequest(notReadable)
        assertThat(first.statusCode.value()).isEqualTo(400)
        assertThat(first.body).isNotNull()
        assertThat(first.body!!.message).isEqualTo("Invalid request")
        assertThat(first.body!!.data).isNull()

        val second = handler.handleBadRequest(invalidArguments)
        assertThat(second.statusCode.value()).isEqualTo(400)
        assertThat(second.body).isNotNull()
        assertThat(second.body!!.message).isEqualTo("Invalid request")
        assertThat(second.body!!.data).isNull()
    }

    @Test
    fun `unexpected runtime exception maps to 500 without leaking details`() {
        val response = handler.handleGeneric(IllegalStateException("senha do banco vazou"))

        assertThat(response.statusCode.value()).isEqualTo(500)
        assertThat(response.body).isNotNull()
        assertThat(response.body!!.message).isEqualTo("Internal server error")
        assertThat(response.body!!.message).doesNotContain("senha")
        assertThat(response.body!!.data).isNull()
    }

    @Test
    fun `generic handler also covers plain runtime exceptions`() {
        val response = handler.handleGeneric(RuntimeException("detalhe interno"))

        assertThat(response.statusCode.value()).isEqualTo(500)
        assertThat(response.body!!.message).isEqualTo("Internal server error")
    }
}
