package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.responses.FlashcardDeckResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardResponseDTO
import org.springframework.data.domain.Page
import java.util.UUID

interface FlashcardService {
    fun findAllDecks(page: Int, size: Int): Page<FlashcardDeckResponseDTO>
    fun findDeck(id: UUID?): FlashcardDeckResponseDTO
    fun addDeck(request: FlashcardDeckRequestDTO): FlashcardDeckResponseDTO
    fun updateDeck(id: UUID?, request: FlashcardDeckRequestDTO): FlashcardDeckResponseDTO
    fun deleteDeck(id: UUID?)

    fun findCards(deckId: UUID?, page: Int, size: Int): Page<FlashcardResponseDTO>
    fun findDue(until: java.util.Date, page: Int, size: Int): Page<FlashcardResponseDTO>
    fun addCard(deckId: UUID?, request: FlashcardRequestDTO): FlashcardResponseDTO
    fun updateCard(id: UUID?, request: FlashcardRequestDTO): FlashcardResponseDTO
    fun reviewCard(id: UUID?, request: FlashcardReviewRequestDTO): FlashcardResponseDTO
    fun deleteCard(id: UUID?)
    fun removeCardAudio(id: UUID?)
}
