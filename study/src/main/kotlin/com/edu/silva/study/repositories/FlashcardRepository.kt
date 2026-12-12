package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.Flashcard
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Date
import java.util.Optional
import java.util.UUID

interface FlashcardRepository : JpaRepository<Flashcard, UUID> {
    fun findByIdAndUserId(id: UUID, userId: UUID): Optional<Flashcard>
    fun findAllByUserIdAndDeckId(userId: UUID, deckId: UUID, pageable: Pageable): Page<Flashcard>
    fun findAllByUserIdAndDueDateLessThanEqual(userId: UUID, dueDate: Date, pageable: Pageable): Page<Flashcard>
    fun countByUserIdAndDeckIdAndDueDateLessThanEqual(userId: UUID, deckId: UUID, dueDate: Date): Long
    fun countByUserIdAndDeckId(userId: UUID, deckId: UUID): Long
}
