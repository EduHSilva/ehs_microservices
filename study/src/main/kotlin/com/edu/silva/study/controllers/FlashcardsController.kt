package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.common.PageResponse
import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.responses.FlashcardDeckResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardResponseDTO
import com.edu.silva.study.services.FlashcardService
import jakarta.validation.Valid
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.Date
import java.util.UUID

private const val BASE_URL = "/flashcards"

@RestController
class FlashcardsController(
    private val service: FlashcardService
) {

    @GetMapping("$BASE_URL/decks")
    fun decks(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "50") size: Int
    ): ResponseEntity<DefaultResponse<PageResponse<FlashcardDeckResponseDTO?>?>> {
        val decks = service.findAllDecks(page, size)
        return ResponseEntity.ok(DefaultResponse.paged("Find all flashcard decks successfully", decks, "$BASE_URL/decks"))
    }

    @GetMapping("$BASE_URL/decks/{id}")
    fun deck(@PathVariable id: UUID): ResponseEntity<DefaultResponse<FlashcardDeckResponseDTO>> {
        return ResponseEntity.ok(DefaultResponse("Flashcard deck find successfully", service.findDeck(id), "$BASE_URL/decks", id))
    }

    @PostMapping("$BASE_URL/decks")
    fun createDeck(@RequestBody @Valid request: FlashcardDeckRequestDTO): ResponseEntity<DefaultResponse<FlashcardDeckResponseDTO>> {
        val deck = service.addDeck(request)
        return ResponseEntity.ok(DefaultResponse("Flashcard deck successfully created", deck, "$BASE_URL/decks", deck.id))
    }

    @PutMapping("$BASE_URL/decks/{id}")
    fun updateDeck(
        @PathVariable id: UUID,
        @RequestBody @Valid request: FlashcardDeckRequestDTO
    ): ResponseEntity<DefaultResponse<FlashcardDeckResponseDTO>> {
        val deck = service.updateDeck(id, request)
        return ResponseEntity.ok(DefaultResponse("Flashcard deck successfully updated", deck, "$BASE_URL/decks", id))
    }

    @DeleteMapping("$BASE_URL/decks/{id}")
    fun deleteDeck(@PathVariable id: UUID): ResponseEntity<DefaultResponse<Void>> {
        service.deleteDeck(id)
        return ResponseEntity.ok(DefaultResponse("Flashcard deck successfully deleted", null, "$BASE_URL/decks", id))
    }

    @GetMapping("$BASE_URL/decks/{deckId}/cards")
    fun cards(
        @PathVariable deckId: UUID,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "200") size: Int
    ): ResponseEntity<DefaultResponse<PageResponse<FlashcardResponseDTO?>?>> {
        val cards = service.findCards(deckId, page, size)
        return ResponseEntity.ok(DefaultResponse.paged("Find all flashcards successfully", cards, "$BASE_URL/decks/$deckId/cards"))
    }

    @GetMapping("$BASE_URL/due")
    fun due(
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) until: Date?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "200") size: Int
    ): ResponseEntity<DefaultResponse<PageResponse<FlashcardResponseDTO?>?>> {
        val cards = service.findDue(until ?: Date(), page, size)
        return ResponseEntity.ok(DefaultResponse.paged("Find due flashcards successfully", cards, "$BASE_URL/due"))
    }

    @PostMapping("$BASE_URL/decks/{deckId}/cards")
    fun createCard(
        @PathVariable deckId: UUID,
        @RequestBody @Valid request: FlashcardRequestDTO
    ): ResponseEntity<DefaultResponse<FlashcardResponseDTO>> {
        val card = service.addCard(deckId, request)
        return ResponseEntity.ok(DefaultResponse("Flashcard successfully created", card, "$BASE_URL/cards", card.id))
    }

    @PutMapping("$BASE_URL/cards/{id}")
    fun updateCard(
        @PathVariable id: UUID,
        @RequestBody @Valid request: FlashcardRequestDTO
    ): ResponseEntity<DefaultResponse<FlashcardResponseDTO>> {
        val card = service.updateCard(id, request)
        return ResponseEntity.ok(DefaultResponse("Flashcard successfully updated", card, "$BASE_URL/cards", id))
    }

    @PostMapping("$BASE_URL/cards/{id}/review")
    fun reviewCard(
        @PathVariable id: UUID,
        @RequestBody @Valid request: FlashcardReviewRequestDTO
    ): ResponseEntity<DefaultResponse<FlashcardResponseDTO>> {
        val card = service.reviewCard(id, request)
        return ResponseEntity.ok(DefaultResponse("Flashcard successfully reviewed", card, "$BASE_URL/cards", id))
    }

    @DeleteMapping("$BASE_URL/cards/{id}")
    fun deleteCard(@PathVariable id: UUID): ResponseEntity<DefaultResponse<Void>> {
        service.deleteCard(id)
        return ResponseEntity.ok(DefaultResponse("Flashcard successfully deleted", null, "$BASE_URL/cards", id))
    }

    @DeleteMapping("$BASE_URL/cards/{id}/audio")
    fun deleteCardAudio(@PathVariable id: UUID): ResponseEntity<DefaultResponse<Void>> {
        service.removeCardAudio(id)
        return ResponseEntity.ok(DefaultResponse("Flashcard audio successfully removed", null, "$BASE_URL/cards", id))
    }
}
