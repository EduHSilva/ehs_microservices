package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class FlashcardAudioValidatorTest {

    private val validator = FlashcardAudioValidator()

    private fun request(
        provider: String = "GOOGLE_DRIVE",
        fileId: String = "drive-file-1",
        name: String = "aula.mp3",
        mimeType: String = "audio/mpeg",
        sizeBytes: Long = 1024
    ) = FlashcardAudioRequestDTO(provider, fileId, name, mimeType, sizeBytes)

    @Test
    fun `normalizes provider, file id, name and mime type`() {
        val normalized = validator.validate(
            request(
                provider = " google_drive ",
                fileId = "  file-123  ",
                name = "  Aula 01.mp3  ",
                mimeType = " AUDIO/MPEG ; codecs=mp3"
            )
        )

        assertThat(normalized.provider).isEqualTo("GOOGLE_DRIVE")
        assertThat(normalized.fileId).isEqualTo("file-123")
        assertThat(normalized.name).isEqualTo("Aula 01.mp3")
        assertThat(normalized.mimeType).isEqualTo("audio/mpeg")
        assertThat(normalized.sizeBytes).isEqualTo(1024)
    }

    @Test
    fun `accepts every whitelisted audio mime type`() {
        FlashcardAudioValidator.ALLOWED_MIME_TYPES.forEach { mime ->
            val normalized = validator.validate(request(mimeType = mime))
            assertThat(normalized.mimeType).isEqualTo(mime)
        }
    }

    @Test
    fun `accepts exactly the maximum size`() {
        val normalized = validator.validate(request(sizeBytes = FlashcardAudioValidator.DEFAULT_MAX_SIZE_BYTES))
        assertThat(normalized.sizeBytes).isEqualTo(FlashcardAudioValidator.DEFAULT_MAX_SIZE_BYTES)
    }

    @Test
    fun `uses configured max size`() {
        val smallLimitValidator = FlashcardAudioValidator(100L)

        assertThat(smallLimitValidator.validate(request(sizeBytes = 100)).sizeBytes).isEqualTo(100)
        assertThatThrownBy { smallLimitValidator.validate(request(sizeBytes = 101)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("100")
    }

    @Test
    fun `rejects unsupported or blank provider`() {
        assertThatThrownBy { validator.validate(request(provider = "DROPBOX")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("GOOGLE_DRIVE")
        assertThatThrownBy { validator.validate(request(provider = "   ")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("GOOGLE_DRIVE")
    }

    @Test
    fun `rejects blank or oversized file id and name`() {
        assertThatThrownBy { validator.validate(request(fileId = "   ")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("fileId")
        assertThatThrownBy { validator.validate(request(fileId = "a".repeat(256))) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("fileId")

        assertThatThrownBy { validator.validate(request(name = "   ")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("name")
        assertThatThrownBy { validator.validate(request(name = "a".repeat(256))) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("name")

        assertThat(validator.validate(request(fileId = "a".repeat(255), name = "b".repeat(255))).fileId)
            .hasSize(255)
    }

    @Test
    fun `rejects blank and non audio mime types`() {
        assertThatThrownBy { validator.validate(request(mimeType = "  ")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("MIME type")
        assertThatThrownBy { validator.validate(request(mimeType = "video/mp4")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("MIME type")
        assertThatThrownBy { validator.validate(request(mimeType = "application/octet-stream")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("MIME type")
    }

    @Test
    fun `rejects non positive and oversized sizes`() {
        assertThatThrownBy { validator.validate(request(sizeBytes = 0)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("greater than zero")
        assertThatThrownBy { validator.validate(request(sizeBytes = -1)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("greater than zero")
        assertThatThrownBy { validator.validate(request(sizeBytes = FlashcardAudioValidator.DEFAULT_MAX_SIZE_BYTES + 1)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("at most")
    }
}
