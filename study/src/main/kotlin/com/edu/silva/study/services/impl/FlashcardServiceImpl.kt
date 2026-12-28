package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.responses.FlashcardAudioResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardDeckResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardResponseDTO
import com.edu.silva.study.domain.entities.Flashcard
import com.edu.silva.study.domain.entities.FlashcardAudio
import com.edu.silva.study.domain.entities.FlashcardDeck
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.FlashcardAudioRepository
import com.edu.silva.study.repositories.FlashcardDeckRepository
import com.edu.silva.study.repositories.FlashcardRepository
import com.edu.silva.study.services.FlashcardAudioValidator
import com.edu.silva.study.services.FlashcardService
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Date
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

@Service
@Transactional
class FlashcardServiceImpl(
    private val deckRepository: FlashcardDeckRepository,
    private val cardRepository: FlashcardRepository,
    private val audioRepository: FlashcardAudioRepository,
    private val audioValidator: FlashcardAudioValidator
) : FlashcardService {

    override fun findAllDecks(page: Int, size: Int): Page<FlashcardDeckResponseDTO> {
        val userId = UserContext.getUser()
        val now = Date()
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdDate"))
        return deckRepository.findAllByUserId(userId, pageable).map { deck ->
            val deckId = deck.id!!
            val due = cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(userId, deckId, now)
            deck.toResponse(due)
        }
    }

    override fun findDeck(id: UUID?): FlashcardDeckResponseDTO {
        val deck = findDeckEntity(id)
        val now = Date()
        val due = cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(UserContext.getUser(), deck.id!!, now)
        return deck.toResponse(due)
    }

    override fun addDeck(request: FlashcardDeckRequestDTO): FlashcardDeckResponseDTO {
        val deck = FlashcardDeck(
            name = request.name,
            description = normalizeDescription(request.description),
            userId = UserContext.getUser()
        )
        return deckRepository.save(deck).toResponse(0)
    }

    override fun updateDeck(id: UUID?, request: FlashcardDeckRequestDTO): FlashcardDeckResponseDTO {
        val deck = findDeckEntity(id)
        deck.name = request.name
        deck.description = normalizeDescription(request.description)
        val saved = deckRepository.save(deck)
        val due = cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(UserContext.getUser(), saved.id!!, Date())
        return saved.toResponse(due)
    }

    override fun deleteDeck(id: UUID?) {
        deckRepository.delete(findDeckEntity(id))
    }

    override fun findCards(deckId: UUID?, page: Int, size: Int): Page<FlashcardResponseDTO> {
        val deck = findDeckEntity(deckId)
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdDate")))
        return cardRepository.findAllByUserIdAndDeckId(UserContext.getUser(), deck.id!!, pageable).map { it.toResponse() }
    }

    override fun findDue(until: Date, page: Int, size: Int): Page<FlashcardResponseDTO> {
        val pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdDate")))
        return cardRepository.findAllByUserIdAndDueDateLessThanEqual(UserContext.getUser(), until, pageable).map { it.toResponse() }
    }

    override fun addCard(deckId: UUID?, request: FlashcardRequestDTO): FlashcardResponseDTO {
        val userId = UserContext.getUser()
        val deck = findDeckEntity(deckId)
        val audio = request.audio?.let(audioValidator::validate)
        val card = Flashcard(
            deck = deck,
            front = request.front,
            back = request.back,
            userId = userId,
            dueDate = request.dueDate ?: Date(),
            intervalDays = 0,
            easeFactor = 2.5,
            repetitions = 0,
            lastReviewedAt = null
        )
        val saved = cardRepository.save(card)
        if (audio != null) {
            saved.audio = audioRepository.save(audio.toEntity(saved, userId))
        }
        return saved.toResponse()
    }

    override fun updateCard(id: UUID?, request: FlashcardRequestDTO): FlashcardResponseDTO {
        val userId = UserContext.getUser()
        val card = findCardEntity(id)
        val audio = request.audio?.let(audioValidator::validate)
        card.front = request.front
        card.back = request.back
        if (request.dueDate != null) card.dueDate = request.dueDate
        val saved = cardRepository.save(card)
        if (audio != null) {
            val existing = audioRepository.findByFlashcardIdAndUserId(saved.id!!, userId).orElse(null)
            val entity = existing?.also {
                it.provider = audio.provider
                it.fileId = audio.fileId
                it.name = audio.name
                it.mimeType = audio.mimeType
                it.sizeBytes = audio.sizeBytes
                it.userId = userId
            } ?: audio.toEntity(saved, userId)
            saved.audio = audioRepository.save(entity)
        }
        return saved.toResponse()
    }

    override fun reviewCard(id: UUID?, request: FlashcardReviewRequestDTO): FlashcardResponseDTO {
        val card = findCardEntity(id)
        val quality = request.quality.trim().lowercase()
        val now = Date()
        when (quality) {
            "again", "wrong", "errei" -> {
                card.repetitions = 0
                card.intervalDays = 1
                card.easeFactor = adjustEase(card.easeFactor, -0.2)
                card.dueDate = plusDays(now, 1)
            }
            "good", "ok", "acertei" -> {
                card.repetitions = card.repetitions + 1
                card.intervalDays = when (card.repetitions) {
                    1 -> 1
                    2 -> 3
                    else -> max(1, (card.intervalDays * card.easeFactor).roundToInt())
                }
                card.easeFactor = adjustEase(card.easeFactor, 0.05)
                card.dueDate = plusDays(now, card.intervalDays)
            }
            else -> throw InvalidRequestException("Review quality must be 'again' or 'good'")
        }
        card.lastReviewedAt = now
        return cardRepository.save(card).toResponse()
    }

    override fun deleteCard(id: UUID?) {
        cardRepository.delete(findCardEntity(id))
    }

    override fun removeCardAudio(id: UUID?) {
        val card = findCardEntity(id)
        val audio = audioRepository.findByFlashcardIdAndUserId(card.id!!, UserContext.getUser())
            .orElseThrow { EntityNotFoundException("FlashcardAudio", id) }
        card.audio = null
        audioRepository.delete(audio)
    }

    private fun findDeckEntity(id: UUID?): FlashcardDeck {
        if (id == null) throw EntityNotFoundException("FlashcardDeck", id)
        return deckRepository.findByIdAndUserId(id, UserContext.getUser())
            .orElseThrow { EntityNotFoundException("FlashcardDeck", id) }
    }

    private fun findCardEntity(id: UUID?): Flashcard {
        if (id == null) throw EntityNotFoundException("Flashcard", id)
        return cardRepository.findByIdAndUserId(id, UserContext.getUser())
            .orElseThrow { EntityNotFoundException("Flashcard", id) }
    }

    private fun normalizeDescription(value: String?): String? {
        val trimmed = value?.trim()
        return if (trimmed.isNullOrEmpty()) null else trimmed
    }

    private fun adjustEase(current: Double, delta: Double): Double {
        val rounded = ((current + delta) * 100).roundToInt() / 100.0
        return max(1.3, rounded)
    }

    private fun plusDays(date: Date, days: Int): Date {
        val zone = RequestTimeZone.get()
        val day = date.toInstant().atZone(zone).toLocalDate().plusDays(days.toLong())
        return Date.from(day.atStartOfDay(zone).toInstant())
    }

    private fun FlashcardDeck.toResponse(dueCount: Long): FlashcardDeckResponseDTO {
        return FlashcardDeckResponseDTO(
            id = id!!,
            name = name,
            description = description,
            cards = emptyList(),
            dueCount = dueCount
        )
    }

    private fun Flashcard.toResponse(): FlashcardResponseDTO {
        return FlashcardResponseDTO(
            id = id!!,
            deckId = deck?.id,
            front = front,
            back = back,
            dueDate = dueDate,
            intervalDays = intervalDays,
            easeFactor = easeFactor,
            repetitions = repetitions,
            lastReviewedAt = lastReviewedAt,
            audio = audio?.toResponse()
        )
    }

    private fun FlashcardAudioRequestDTO.toEntity(card: Flashcard, userId: UUID): FlashcardAudio {
        return FlashcardAudio(
            flashcard = card,
            userId = userId,
            provider = provider,
            fileId = fileId,
            name = name,
            mimeType = mimeType,
            sizeBytes = sizeBytes
        )
    }

    private fun FlashcardAudio.toResponse(): FlashcardAudioResponseDTO {
        return FlashcardAudioResponseDTO(
            provider = provider,
            fileId = fileId,
            name = name,
            mimeType = mimeType,
            sizeBytes = sizeBytes
        )
    }
}
