package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
class FlashcardAudioValidator(
    @param:Value("\${study.flashcard-audio.max-size-bytes:52428800}")
    private val maxSizeBytes: Long = DEFAULT_MAX_SIZE_BYTES
) {

    fun validate(request: FlashcardAudioRequestDTO): FlashcardAudioRequestDTO {
        val provider = request.provider.trim().uppercase()
        if (provider != PROVIDER_GOOGLE_DRIVE) {
            throw InvalidRequestException("Audio provider must be '$PROVIDER_GOOGLE_DRIVE'")
        }

        val fileId = request.fileId.trim()
        if (fileId.isEmpty()) throw InvalidRequestException("Audio fileId is required")
        if (fileId.length > MAX_FILE_ID_LENGTH) {
            throw InvalidRequestException("Audio fileId must have at most $MAX_FILE_ID_LENGTH characters")
        }

        val name = request.name.trim()
        if (name.isEmpty()) throw InvalidRequestException("Audio name is required")
        if (name.length > MAX_NAME_LENGTH) {
            throw InvalidRequestException("Audio name must have at most $MAX_NAME_LENGTH characters")
        }

        val mimeType = request.mimeType.substringBefore(';').trim().lowercase()
        if (mimeType.isEmpty()) throw InvalidRequestException("Audio MIME type is required")
        if (mimeType !in ALLOWED_MIME_TYPES) {
            throw InvalidRequestException(
                "Audio MIME type must be one of: ${ALLOWED_MIME_TYPES.sorted().joinToString(", ")}"
            )
        }

        val sizeBytes = request.sizeBytes
        if (sizeBytes <= 0) throw InvalidRequestException("Audio size must be greater than zero")
        if (sizeBytes > maxSizeBytes) {
            throw InvalidRequestException("Audio size must be at most $maxSizeBytes bytes")
        }

        return FlashcardAudioRequestDTO(
            provider = provider,
            fileId = fileId,
            name = name,
            mimeType = mimeType,
            sizeBytes = sizeBytes
        )
    }

    companion object {
        const val PROVIDER_GOOGLE_DRIVE = "GOOGLE_DRIVE"
        const val DEFAULT_MAX_SIZE_BYTES = 52_428_800L
        const val MAX_FILE_ID_LENGTH = 255
        const val MAX_NAME_LENGTH = 255

        val ALLOWED_MIME_TYPES: Set<String> = setOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/mp4",
            "audio/m4a",
            "audio/x-m4a",
            "audio/ogg",
            "audio/wav",
            "audio/x-wav",
            "audio/webm",
            "audio/aac",
            "audio/flac",
            "audio/x-flac"
        )
    }
}
