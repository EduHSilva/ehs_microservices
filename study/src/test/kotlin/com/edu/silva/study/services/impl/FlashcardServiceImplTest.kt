package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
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
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.data.Offset.offset
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Optional
import java.util.UUID

class FlashcardServiceImplTest {

    private lateinit var deckRepository: FlashcardDeckRepository
    private lateinit var cardRepository: FlashcardRepository
    private lateinit var audioRepository: FlashcardAudioRepository
    private lateinit var service: FlashcardServiceImpl
    private lateinit var user: UUID
    private val zone = ZoneId.of("America/Sao_Paulo")

    @BeforeEach
    fun setUp() {
        deckRepository = Mockito.mock(FlashcardDeckRepository::class.java)
        cardRepository = Mockito.mock(FlashcardRepository::class.java)
        audioRepository = Mockito.mock(FlashcardAudioRepository::class.java)
        service = FlashcardServiceImpl(deckRepository, cardRepository, audioRepository, FlashcardAudioValidator())
        user = UUID.randomUUID()
        UserContext.setUser(user)
        RequestTimeZone.set(zone.id)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun deck(name: String = "Deck", description: String? = null): FlashcardDeck = FlashcardDeck(
        id = UUID.randomUUID(),
        name = name,
        description = description,
        userId = user
    )

    private fun card(
        deck: FlashcardDeck = deck(),
        front: String = "frente",
        back: String = "verso",
        dueDate: Date = Date(1_700_000_000_000),
        intervalDays: Int = 0,
        easeFactor: Double = 2.5,
        repetitions: Int = 0,
        lastReviewedAt: Date? = null
    ): Flashcard = Flashcard(
        id = UUID.randomUUID(),
        deck = deck,
        front = front,
        back = back,
        userId = user,
        dueDate = dueDate,
        intervalDays = intervalDays,
        easeFactor = easeFactor,
        repetitions = repetitions,
        lastReviewedAt = lastReviewedAt
    )

    private fun audioRequest(
        provider: String = "GOOGLE_DRIVE",
        fileId: String = "file-123",
        name: String = "aula.mp3",
        mimeType: String = "audio/mpeg",
        sizeBytes: Long = 1024
    ): FlashcardAudioRequestDTO = FlashcardAudioRequestDTO(
        provider = provider,
        fileId = fileId,
        name = name,
        mimeType = mimeType,
        sizeBytes = sizeBytes
    )

    private fun audio(
        card: Flashcard? = null,
        id: UUID = UUID.randomUUID(),
        provider: String = "GOOGLE_DRIVE",
        fileId: String = "file-123",
        name: String = "aula.mp3",
        mimeType: String = "audio/mpeg",
        sizeBytes: Long = 1024
    ): FlashcardAudio = FlashcardAudio(
        id = id,
        flashcard = card,
        userId = user,
        provider = provider,
        fileId = fileId,
        name = name,
        mimeType = mimeType,
        sizeBytes = sizeBytes
    )

    private fun stubSavedEntities() {
        Mockito.`when`(cardRepository.save(Mockito.any(Flashcard::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Flashcard
            if (entity.id == null) entity.id = UUID.randomUUID()
            entity
        }
        Mockito.`when`(audioRepository.save(Mockito.any(FlashcardAudio::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as FlashcardAudio
            if (entity.id == null) entity.id = UUID.randomUUID()
            entity
        }
    }

    private fun startOfDayAfter(days: Long): Date =
        Date.from(LocalDate.now(zone).plusDays(days).atStartOfDay(zone).toInstant())

    @Test
    fun `findAllDecks returns due count per deck`() {
        val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdDate"))
        val deckA = deck("A", "desc")
        val deckB = deck("B")
        Mockito.`when`(deckRepository.findAllByUserId(user, pageable))
            .thenReturn(PageImpl(listOf(deckA, deckB), pageable, 2))
        Mockito.`when`(
            cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(
                Mockito.eq(user) ?: user, Mockito.eq(deckA.id!!) ?: deckA.id!!, Mockito.any(Date::class.java) ?: Date()
            )
        ).thenReturn(3L)
        Mockito.`when`(
            cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(
                Mockito.eq(user) ?: user, Mockito.eq(deckB.id!!) ?: deckB.id!!, Mockito.any(Date::class.java) ?: Date()
            )
        ).thenReturn(0L)

        val page = service.findAllDecks(0, 10)

        assertThat(page.content).hasSize(2)
        assertThat(page.content[0].name).isEqualTo("A")
        assertThat(page.content[0].description).isEqualTo("desc")
        assertThat(page.content[0].dueCount).isEqualTo(3)
        assertThat(page.content[1].dueCount).isZero()
        assertThat(page.content[0].cards).isEmpty()
    }

    @Test
    fun `findDeck returns deck with due count and validates id`() {
        val deck = deck("Deck")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(
            cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(
                Mockito.eq(user) ?: user, Mockito.eq(deck.id!!) ?: deck.id!!, Mockito.any(Date::class.java) ?: Date()
            )
        ).thenReturn(2L)

        val response = service.findDeck(deck.id)

        assertThat(response.id).isEqualTo(deck.id)
        assertThat(response.dueCount).isEqualTo(2)
        Mockito.verify(deckRepository).findByIdAndUserId(deck.id!!, user)

        assertThatThrownBy { service.findDeck(null) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(deckRepository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.findDeck(missing) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `addDeck trims description and stores current user`() {
        Mockito.`when`(deckRepository.save(Mockito.any(FlashcardDeck::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as FlashcardDeck
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.addDeck(FlashcardDeckRequestDTO("Deck", "  Descrição  "))

        assertThat(response.id).isNotNull()
        assertThat(response.name).isEqualTo("Deck")
        assertThat(response.description).isEqualTo("Descrição")
        assertThat(response.dueCount).isZero()
        val captor = ArgumentCaptor.forClass(FlashcardDeck::class.java)
        Mockito.verify(deckRepository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
        assertThat(captor.value.description).isEqualTo("Descrição")
    }

    @Test
    fun `addDeck converts null or blank description to null`() {
        Mockito.`when`(deckRepository.save(Mockito.any(FlashcardDeck::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as FlashcardDeck
            entity.id = UUID.randomUUID()
            entity
        }

        val blank = service.addDeck(FlashcardDeckRequestDTO("Deck", "   "))
        val missing = service.addDeck(FlashcardDeckRequestDTO("Deck", null))

        assertThat(blank.description).isNull()
        assertThat(missing.description).isNull()
    }

    @Test
    fun `updateDeck changes fields and returns due count`() {
        val deck = deck("Antigo", "desc")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(deckRepository.save(deck)).thenReturn(deck)
        Mockito.`when`(
            cardRepository.countByUserIdAndDeckIdAndDueDateLessThanEqual(
                Mockito.eq(user) ?: user, Mockito.eq(deck.id!!) ?: deck.id!!, Mockito.any(Date::class.java) ?: Date()
            )
        ).thenReturn(4L)

        val response = service.updateDeck(deck.id, FlashcardDeckRequestDTO("Novo", "  Nova  "))

        assertThat(deck.name).isEqualTo("Novo")
        assertThat(deck.description).isEqualTo("Nova")
        assertThat(response.dueCount).isEqualTo(4)
    }

    @Test
    fun `updateDeck validates id and existing deck`() {
        assertThatThrownBy { service.updateDeck(null, FlashcardDeckRequestDTO("x")) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(deckRepository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.updateDeck(id, FlashcardDeckRequestDTO("x")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `deleteDeck removes deck of current user`() {
        val deck = deck("Deck")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))

        service.deleteDeck(deck.id)

        Mockito.verify(deckRepository).delete(deck)
    }

    @Test
    fun `deleteDeck rejects null id and missing deck`() {
        assertThatThrownBy { service.deleteDeck(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(deckRepository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.deleteDeck(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(deckRepository, Mockito.never()).delete(Mockito.any(FlashcardDeck::class.java))
    }

    @Test
    fun `findCards maps cards ordered by due date`() {
        val deck = deck("Deck")
        val card = card(deck, "front", "back", intervalDays = 2, easeFactor = 2.4, repetitions = 1)
        val pageable = PageRequest.of(
            1, 20,
            Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdDate"))
        )
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(cardRepository.findAllByUserIdAndDeckId(user, deck.id!!, pageable))
            .thenReturn(PageImpl(listOf(card), pageable, 1))

        val page = service.findCards(deck.id, 1, 20)

        assertThat(page.content).hasSize(1)
        val response = page.content.first()
        assertThat(response.id).isEqualTo(card.id)
        assertThat(response.deckId).isEqualTo(deck.id)
        assertThat(response.front).isEqualTo("front")
        assertThat(response.back).isEqualTo("back")
        assertThat(response.intervalDays).isEqualTo(2)
        assertThat(response.easeFactor).isEqualTo(2.4)
        assertThat(response.repetitions).isEqualTo(1)
    }

    @Test
    fun `findCards validates deck`() {
        assertThatThrownBy { service.findCards(null, 0, 10) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val id = UUID.randomUUID()
        Mockito.`when`(deckRepository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.findCards(id, 0, 10) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `findDue returns cards due until given date`() {
        val until = Date(1_800_000_000_000)
        val card = card()
        val pageable = PageRequest.of(
            0, 200,
            Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdDate"))
        )
        Mockito.`when`(cardRepository.findAllByUserIdAndDueDateLessThanEqual(user, until, pageable))
            .thenReturn(PageImpl(listOf(card), pageable, 1))

        val page = service.findDue(until, 0, 200)

        assertThat(page.content).hasSize(1)
        assertThat(page.content.first().id).isEqualTo(card.id)
        Mockito.verify(cardRepository).findAllByUserIdAndDueDateLessThanEqual(user, until, pageable)
    }

    @Test
    fun `addCard sets default scheduling values and current user`() {
        val deck = deck("Deck")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(cardRepository.save(Mockito.any(Flashcard::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Flashcard
            entity.id = UUID.randomUUID()
            entity
        }
        val before = Date()

        val response = service.addCard(deck.id, FlashcardRequestDTO("front", "back"))

        assertThat(response.id).isNotNull()
        assertThat(response.deckId).isEqualTo(deck.id)
        assertThat(response.front).isEqualTo("front")
        assertThat(response.back).isEqualTo("back")
        assertThat(response.intervalDays).isZero()
        assertThat(response.easeFactor).isEqualTo(2.5)
        assertThat(response.repetitions).isZero()
        assertThat(response.lastReviewedAt).isNull()
        assertThat(response.audio).isNull()
        assertThat(response.dueDate.time).isGreaterThanOrEqualTo(before.time)
        val captor = ArgumentCaptor.forClass(Flashcard::class.java)
        Mockito.verify(cardRepository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
        assertThat(captor.value.deck).isSameAs(deck)
        Mockito.verify(audioRepository, Mockito.never()).save(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `addCard keeps provided due date and validates deck`() {
        val deck = deck("Deck")
        val due = Date(1_900_000_000_000)
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(cardRepository.save(Mockito.any(Flashcard::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Flashcard
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.addCard(deck.id, FlashcardRequestDTO("front", "back", due))

        assertThat(response.dueDate).isEqualTo(due)

        assertThatThrownBy { service.addCard(null, FlashcardRequestDTO("f", "b")) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(deckRepository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.addCard(missing, FlashcardRequestDTO("f", "b")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `updateCard changes content and preserves due date when request omits it`() {
        val card = card(dueDate = Date(1_700_000_000_000))
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)

        val response = service.updateCard(card.id, FlashcardRequestDTO("novo front", "novo back"))

        assertThat(card.front).isEqualTo("novo front")
        assertThat(card.back).isEqualTo("novo back")
        assertThat(card.dueDate).isEqualTo(Date(1_700_000_000_000))
        assertThat(response.front).isEqualTo("novo front")
    }

    @Test
    fun `updateCard changes due date when provided and validates missing card`() {
        val card = card(dueDate = Date(1_700_000_000_000))
        val newDue = Date(1_950_000_000_000)
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)

        val response = service.updateCard(card.id, FlashcardRequestDTO("f", "b", newDue))

        assertThat(response.dueDate).isEqualTo(newDue)

        assertThatThrownBy { service.updateCard(null, FlashcardRequestDTO("f", "b")) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(cardRepository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.updateCard(missing, FlashcardRequestDTO("f", "b")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    private fun stubCardForReview(card: Flashcard) {
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)
    }

    @Test
    fun `reviewCard again resets repetitions and schedules next day at start of day`() {
        val card = card(intervalDays = 10, easeFactor = 2.5, repetitions = 4)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("  ERREI  "))

        assertThat(response.repetitions).isZero()
        assertThat(response.intervalDays).isEqualTo(1)
        assertThat(response.easeFactor).isCloseTo(2.3, offset(1e-9))
        assertThat(response.dueDate).isEqualTo(startOfDayAfter(1))
        assertThat(response.lastReviewedAt).isNotNull()
    }

    @Test
    fun `reviewCard again respects minimum ease factor`() {
        val card = card(easeFactor = 1.35, repetitions = 2)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("wrong"))

        assertThat(response.easeFactor).isCloseTo(1.3, offset(1e-9))
        assertThat(response.repetitions).isZero()
        assertThat(response.intervalDays).isEqualTo(1)
    }

    @Test
    fun `reviewCard good first repetition schedules one day`() {
        val card = card(easeFactor = 2.3, repetitions = 0)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("good"))

        assertThat(response.repetitions).isEqualTo(1)
        assertThat(response.intervalDays).isEqualTo(1)
        assertThat(response.easeFactor).isCloseTo(2.35, offset(1e-9))
        assertThat(response.dueDate).isEqualTo(startOfDayAfter(1))
        assertThat(response.lastReviewedAt).isNotNull()
    }

    @Test
    fun `reviewCard good second repetition schedules three days`() {
        val card = card(intervalDays = 5, easeFactor = 2.5, repetitions = 1)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("acertei"))

        assertThat(response.repetitions).isEqualTo(2)
        assertThat(response.intervalDays).isEqualTo(3)
        assertThat(response.easeFactor).isCloseTo(2.55, offset(1e-9))
        assertThat(response.dueDate).isEqualTo(startOfDayAfter(3))
    }

    @Test
    fun `reviewCard good later repetition multiplies interval by ease factor`() {
        val card = card(intervalDays = 4, easeFactor = 2.0, repetitions = 2)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("ok"))

        assertThat(response.repetitions).isEqualTo(3)
        assertThat(response.intervalDays).isEqualTo(8)
        assertThat(response.easeFactor).isCloseTo(2.05, offset(1e-9))
        assertThat(response.dueDate).isEqualTo(startOfDayAfter(8))
    }

    @Test
    fun `reviewCard good respects minimum ease factor`() {
        val card = card(intervalDays = 10, easeFactor = 1.0, repetitions = 2)
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("good"))

        assertThat(response.intervalDays).isEqualTo(10)
        assertThat(response.easeFactor).isCloseTo(1.3, offset(1e-9))
    }

    @Test
    fun `reviewCard rejects invalid quality without saving`() {
        val card = card(repetitions = 2, intervalDays = 4, easeFactor = 2.5)
        stubCardForReview(card)

        assertThatThrownBy { service.reviewCard(card.id, FlashcardReviewRequestDTO("easy")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("again")

        Mockito.verify(cardRepository, Mockito.never()).save(card)
        assertThat(card.repetitions).isEqualTo(2)
        assertThat(card.intervalDays).isEqualTo(4)
        assertThat(card.lastReviewedAt).isNull()
    }

    @Test
    fun `reviewCard rejects null id and missing card`() {
        assertThatThrownBy { service.reviewCard(null, FlashcardReviewRequestDTO("good")) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(cardRepository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.reviewCard(id, FlashcardReviewRequestDTO("good")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `deleteCard removes card of current user`() {
        val card = card()
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))

        service.deleteCard(card.id)

        Mockito.verify(cardRepository).delete(card)
        Mockito.verify(audioRepository, Mockito.never()).delete(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `deleteCard rejects null id and missing card`() {
        assertThatThrownBy { service.deleteCard(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(cardRepository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.deleteCard(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(cardRepository, Mockito.never()).delete(Mockito.any(Flashcard::class.java))
    }

    @Test
    fun `addCard with audio stores normalized metadata for current user`() {
        val deck = deck("Deck")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        stubSavedEntities()
        val request = FlashcardRequestDTO(
            "front",
            "back",
            audio = audioRequest(
                provider = " google_drive ",
                fileId = " file-123 ",
                name = " aula.mp3 ",
                mimeType = "AUDIO/MPEG; codecs=mp3",
                sizeBytes = 2048
            )
        )

        val response = service.addCard(deck.id, request)

        assertThat(response.audio).isNotNull
        assertThat(response.audio!!.provider).isEqualTo("GOOGLE_DRIVE")
        assertThat(response.audio!!.fileId).isEqualTo("file-123")
        assertThat(response.audio!!.name).isEqualTo("aula.mp3")
        assertThat(response.audio!!.mimeType).isEqualTo("audio/mpeg")
        assertThat(response.audio!!.sizeBytes).isEqualTo(2048)
        val cardCaptor = ArgumentCaptor.forClass(Flashcard::class.java)
        Mockito.verify(cardRepository).save(cardCaptor.capture())
        val audioCaptor = ArgumentCaptor.forClass(FlashcardAudio::class.java)
        Mockito.verify(audioRepository).save(audioCaptor.capture())
        val savedAudio = audioCaptor.value
        assertThat(savedAudio.flashcard).isSameAs(cardCaptor.value)
        assertThat(savedAudio.userId).isEqualTo(user)
        assertThat(savedAudio.provider).isEqualTo("GOOGLE_DRIVE")
        assertThat(savedAudio.fileId).isEqualTo("file-123")
        assertThat(savedAudio.name).isEqualTo("aula.mp3")
        assertThat(savedAudio.mimeType).isEqualTo("audio/mpeg")
        assertThat(savedAudio.sizeBytes).isEqualTo(2048)
        assertThat(cardCaptor.value.audio).isSameAs(savedAudio)
    }

    @Test
    fun `addCard rejects invalid audio before saving card`() {
        val deck = deck("Deck")
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))

        assertThatThrownBy {
            service.addCard(deck.id, FlashcardRequestDTO("front", "back", audio = audioRequest(mimeType = "video/mp4")))
        }.isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("MIME")

        Mockito.verify(cardRepository, Mockito.never()).save(Mockito.any(Flashcard::class.java))
        Mockito.verify(audioRepository, Mockito.never()).save(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `updateCard without audio preserves existing audio metadata`() {
        val card = card()
        val existing = audio(card, fileId = "keep-me", name = "mantido.mp3")
        card.audio = existing
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)

        val response = service.updateCard(card.id, FlashcardRequestDTO("novo front", "novo back"))

        assertThat(response.audio).isNotNull
        assertThat(response.audio!!.fileId).isEqualTo("keep-me")
        assertThat(response.audio!!.name).isEqualTo("mantido.mp3")
        assertThat(card.audio).isSameAs(existing)
        Mockito.verify(audioRepository, Mockito.never()).findByFlashcardIdAndUserId(card.id!!, user)
        Mockito.verify(audioRepository, Mockito.never()).save(Mockito.any(FlashcardAudio::class.java))
        Mockito.verify(audioRepository, Mockito.never()).delete(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `updateCard with audio creates metadata when card has none`() {
        val card = card()
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)
        Mockito.`when`(audioRepository.findByFlashcardIdAndUserId(card.id!!, user)).thenReturn(Optional.empty())
        Mockito.`when`(audioRepository.save(Mockito.any(FlashcardAudio::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as FlashcardAudio
            if (entity.id == null) entity.id = UUID.randomUUID()
            entity
        }

        val response = service.updateCard(card.id, FlashcardRequestDTO("front", "back", audio = audioRequest()))

        assertThat(response.audio).isNotNull
        assertThat(response.audio!!.fileId).isEqualTo("file-123")
        assertThat(card.audio).isNotNull
        val captor = ArgumentCaptor.forClass(FlashcardAudio::class.java)
        Mockito.verify(audioRepository).save(captor.capture())
        assertThat(captor.value.flashcard).isSameAs(card)
        assertThat(captor.value.userId).isEqualTo(user)
    }

    @Test
    fun `updateCard with audio replaces existing metadata in place`() {
        val card = card()
        val existing = audio(card, fileId = "old-file", name = "antigo.mp3")
        val existingId = existing.id
        card.audio = existing
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenReturn(card)
        Mockito.`when`(audioRepository.findByFlashcardIdAndUserId(card.id!!, user)).thenReturn(Optional.of(existing))
        Mockito.`when`(audioRepository.save(existing)).thenReturn(existing)

        val response = service.updateCard(
            card.id,
            FlashcardRequestDTO(
                "front",
                "back",
                audio = audioRequest(fileId = "new-file", name = "novo.mp3", mimeType = "audio/ogg", sizeBytes = 4096)
            )
        )

        assertThat(existing.id).isEqualTo(existingId)
        assertThat(existing.fileId).isEqualTo("new-file")
        assertThat(existing.name).isEqualTo("novo.mp3")
        assertThat(existing.mimeType).isEqualTo("audio/ogg")
        assertThat(existing.sizeBytes).isEqualTo(4096)
        assertThat(existing.userId).isEqualTo(user)
        assertThat(response.audio).isNotNull
        assertThat(response.audio!!.fileId).isEqualTo("new-file")
        assertThat(response.audio!!.mimeType).isEqualTo("audio/ogg")
        Mockito.verify(audioRepository).save(existing)
    }

    @Test
    fun `updateCard validates audio before changing card`() {
        val card = card(front = "original", back = "original back")
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))

        assertThatThrownBy {
            service.updateCard(card.id, FlashcardRequestDTO("novo", "novo back", audio = audioRequest(sizeBytes = 0)))
        }.isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("greater than zero")

        assertThat(card.front).isEqualTo("original")
        assertThat(card.back).isEqualTo("original back")
        Mockito.verify(cardRepository, Mockito.never()).save(Mockito.any(Flashcard::class.java))
        Mockito.verify(audioRepository, Mockito.never()).save(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `removeCardAudio deletes audio metadata of current user`() {
        val card = card()
        val existing = audio(card)
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(audioRepository.findByFlashcardIdAndUserId(card.id!!, user)).thenReturn(Optional.of(existing))

        service.removeCardAudio(card.id)

        Mockito.verify(audioRepository).delete(existing)
        Mockito.verify(cardRepository, Mockito.never()).delete(Mockito.any(Flashcard::class.java))
    }

    @Test
    fun `removeCardAudio rejects null card, missing card and missing audio`() {
        assertThatThrownBy { service.removeCardAudio(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val missingCardId = UUID.randomUUID()
        Mockito.`when`(cardRepository.findByIdAndUserId(missingCardId, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.removeCardAudio(missingCardId) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val card = card()
        Mockito.`when`(cardRepository.findByIdAndUserId(card.id!!, user)).thenReturn(Optional.of(card))
        Mockito.`when`(audioRepository.findByFlashcardIdAndUserId(card.id!!, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.removeCardAudio(card.id) }
            .isInstanceOf(EntityNotFoundException::class.java)
            .hasMessageContaining("FlashcardAudio")

        Mockito.verify(audioRepository, Mockito.never()).delete(Mockito.any(FlashcardAudio::class.java))
    }

    @Test
    fun `findCards and findDue map audio metadata in card responses`() {
        val deck = deck("Deck")
        val card = card(deck)
        card.audio = audio(card, fileId = "drive-file", name = "resumo.ogg", mimeType = "audio/ogg", sizeBytes = 900)
        val pageable = PageRequest.of(
            0, 20,
            Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdDate"))
        )
        Mockito.`when`(deckRepository.findByIdAndUserId(deck.id!!, user)).thenReturn(Optional.of(deck))
        Mockito.`when`(cardRepository.findAllByUserIdAndDeckId(user, deck.id!!, pageable))
            .thenReturn(PageImpl(listOf(card), pageable, 1))
        Mockito.`when`(cardRepository.findAllByUserIdAndDueDateLessThanEqual(user, Date(1_800_000_000_000), pageable))
            .thenReturn(PageImpl(listOf(card), pageable, 1))

        val cardsPage = service.findCards(deck.id, 0, 20)
        val duePage = service.findDue(Date(1_800_000_000_000), 0, 20)

        listOf(cardsPage.content.first(), duePage.content.first()).forEach { response ->
            assertThat(response.audio).isNotNull
            assertThat(response.audio!!.provider).isEqualTo("GOOGLE_DRIVE")
            assertThat(response.audio!!.fileId).isEqualTo("drive-file")
            assertThat(response.audio!!.name).isEqualTo("resumo.ogg")
            assertThat(response.audio!!.mimeType).isEqualTo("audio/ogg")
            assertThat(response.audio!!.sizeBytes).isEqualTo(900)
        }
    }

    @Test
    fun `reviewCard keeps audio metadata in response`() {
        val card = card()
        card.audio = audio(card, fileId = "review-file")
        stubCardForReview(card)

        val response = service.reviewCard(card.id, FlashcardReviewRequestDTO("good"))

        assertThat(response.audio).isNotNull
        assertThat(response.audio!!.fileId).isEqualTo("review-file")
    }
}
