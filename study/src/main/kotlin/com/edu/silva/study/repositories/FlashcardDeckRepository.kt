package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.FlashcardDeck
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface FlashcardDeckRepository : JpaRepository<FlashcardDeck, UUID> {
    fun findByIdAndUserId(id: UUID, userId: UUID): Optional<FlashcardDeck>
    fun findAllByUserId(userId: UUID, pageable: Pageable): Page<FlashcardDeck>
}
