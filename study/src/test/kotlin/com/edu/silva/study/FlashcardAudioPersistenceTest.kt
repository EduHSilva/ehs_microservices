package com.edu.silva.study

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.entities.Flashcard
import com.edu.silva.study.domain.entities.FlashcardAudio
import com.edu.silva.study.domain.entities.FlashcardDeck
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.repositories.FlashcardAudioRepository
import com.edu.silva.study.repositories.FlashcardDeckRepository
import com.edu.silva.study.repositories.FlashcardRepository
import com.edu.silva.study.services.FlashcardAudioValidator
import com.edu.silva.study.services.FlashcardService
import com.edu.silva.study.services.impl.FlashcardServiceImpl
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.annotation.Transactional
import java.util.Date
import java.util.UUID

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(FlashcardServiceImpl::class, FlashcardAudioValidator::class)
@Transactional
class FlashcardAudioPersistenceTest {

    @Autowired
    private lateinit var deckRepository: FlashcardDeckRepository

    @Autowired
    private lateinit var cardRepository: FlashcardRepository

    @Autowired
    private lateinit var audioRepository: FlashcardAudioRepository

    @Autowired
    private lateinit var flashcardService: FlashcardService

    @Autowired
    private lateinit var entityManager: EntityManager

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun persistCardWithAudio(userId: UUID): Pair<Flashcard, FlashcardAudio> {
        val deck = deckRepository.save(FlashcardDeck(name = "Deck", userId = userId))
        val card = Flashcard(
            deck = deck,
            front = "frente",
            back = "verso",
            userId = userId,
            dueDate = Date()
        )
        val audio = FlashcardAudio(
            flashcard = card,
            userId = userId,
            provider = "GOOGLE_DRIVE",
            fileId = "drive-file-1",
            name = "aula.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 2048
        )
        card.audio = audio
        val savedCard = cardRepository.saveAndFlush(card)
        return savedCard to savedCard.audio!!
    }

    private fun audioRequest(fileId: String = "drive-file-2") = FlashcardAudioRequestDTO(
        provider = "GOOGLE_DRIVE",
        fileId = fileId,
        name = "novo.mp3",
        mimeType = "audio/mpeg",
        sizeBytes = 4096
    )

    @Test
    fun `deleting card cascades audio metadata deletion`() {
        val userId = UUID.randomUUID()
        val (card, audio) = persistCardWithAudio(userId)
        val audioId = audio.id!!
        entityManager.flush()
        entityManager.clear()

        val loaded = cardRepository.findByIdAndUserId(card.id!!, userId).orElseThrow()
        cardRepository.delete(loaded)
        entityManager.flush()
        entityManager.clear()

        assertThat(audioRepository.findById(audioId)).isEmpty()
        assertThat(cardRepository.findByIdAndUserId(card.id!!, userId)).isEmpty()
    }

    @Test
    fun `audio lookups are scoped by user and respect one audio per card`() {
        val userId = UUID.randomUUID()
        val otherUser = UUID.randomUUID()
        val (card, audio) = persistCardWithAudio(userId)
        entityManager.flush()
        entityManager.clear()

        assertThat(audioRepository.findByIdAndUserId(audio.id!!, userId)).isPresent()
        assertThat(audioRepository.findByIdAndUserId(audio.id!!, otherUser)).isEmpty()
        assertThat(audioRepository.findByFlashcardIdAndUserId(card.id!!, userId)).isPresent()
        assertThat(audioRepository.findByFlashcardIdAndUserId(card.id!!, otherUser)).isEmpty()
    }

    @Test
    fun `service update without audio preserves metadata and with audio replaces it in place`() {
        val userId = UUID.randomUUID()
        UserContext.setUser(userId)
        val (card, audio) = persistCardWithAudio(userId)
        val audioId = audio.id!!
        entityManager.flush()
        entityManager.clear()

        val preserved = flashcardService.updateCard(card.id, FlashcardRequestDTO("nova frente", "novo verso"))
        assertThat(preserved.audio).isNotNull
        assertThat(preserved.audio!!.fileId).isEqualTo("drive-file-1")
        assertThat(audioRepository.findByIdAndUserId(audioId, userId)).isPresent()

        val replaced = flashcardService.updateCard(
            card.id,
            FlashcardRequestDTO("nova frente", "novo verso", audio = audioRequest("drive-file-2"))
        )
        entityManager.flush()
        entityManager.clear()

        assertThat(replaced.audio).isNotNull
        assertThat(replaced.audio!!.fileId).isEqualTo("drive-file-2")
        assertThat(replaced.audio!!.sizeBytes).isEqualTo(4096)
        val reloaded = audioRepository.findByFlashcardIdAndUserId(card.id!!, userId).orElseThrow()
        assertThat(reloaded.id).isEqualTo(audioId)
        assertThat(reloaded.fileId).isEqualTo("drive-file-2")
        assertThat(audioRepository.findAll().count { it.flashcard?.id == card.id }).isEqualTo(1)
    }

    @Test
    fun `service creates card with audio and exposes it in cards and due listings`() {
        val userId = UUID.randomUUID()
        UserContext.setUser(userId)
        val deck = deckRepository.save(FlashcardDeck(name = "Deck", userId = userId))

        val created = flashcardService.addCard(
            deck.id,
            FlashcardRequestDTO("frente", "verso", audio = audioRequest())
        )
        entityManager.flush()
        entityManager.clear()

        assertThat(created.audio).isNotNull
        assertThat(created.audio!!.fileId).isEqualTo("drive-file-2")

        val cards = flashcardService.findCards(deck.id, 0, 10)
        assertThat(cards.content.single().audio?.fileId).isEqualTo("drive-file-2")

        val due = flashcardService.findDue(Date(created.dueDate.time + 1000), 0, 10)
        assertThat(due.content.single { it.id == created.id }.audio?.fileId).isEqualTo("drive-file-2")
    }

    @Test
    fun `service remove audio deletes metadata and keeps card`() {
        val userId = UUID.randomUUID()
        UserContext.setUser(userId)
        val (card, audio) = persistCardWithAudio(userId)
        val audioId = audio.id!!
        entityManager.flush()
        entityManager.clear()

        flashcardService.removeCardAudio(card.id)
        entityManager.flush()
        entityManager.clear()

        assertThat(audioRepository.findById(audioId)).isEmpty()
        assertThat(cardRepository.findByIdAndUserId(card.id!!, userId)).isPresent()
    }
}
