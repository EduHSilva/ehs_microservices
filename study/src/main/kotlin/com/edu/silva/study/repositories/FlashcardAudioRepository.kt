package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.FlashcardAudio
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface FlashcardAudioRepository : JpaRepository<FlashcardAudio, UUID> {
    fun findByIdAndUserId(id: UUID, userId: UUID): Optional<FlashcardAudio>
    fun findByFlashcardIdAndUserId(flashcardId: UUID, userId: UUID): Optional<FlashcardAudio>
}
