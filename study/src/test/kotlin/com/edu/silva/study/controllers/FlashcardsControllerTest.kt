package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.responses.FlashcardAudioResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardDeckResponseDTO
import com.edu.silva.study.domain.dto.responses.FlashcardResponseDTO
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.FlashcardService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.mockito.invocation.InvocationOnMock
import org.mockito.stubbing.Answer
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.util.Date
import java.util.UUID

class FlashcardsControllerTest {

    private lateinit var flashcardService: FlashcardService
    private lateinit var controller: FlashcardsController

    @BeforeEach
    fun setUp() {
        flashcardService = Mockito.mock(FlashcardService::class.java)
        controller = FlashcardsController(flashcardService)
    }

    private fun webClient(currentController: FlashcardsController = controller): RestTestClient {
        val builder = MockMvcBuilders.standaloneSetup(currentController)
        builder.setControllerAdvice(GlobalExceptionsHandler())
        return RestTestClient.bindTo(builder.build()).build()
    }

    private fun card(
        id: UUID = UUID.randomUUID(),
        deckId: UUID? = UUID.randomUUID(),
        dueDate: Date = Date(1_700_000_000_000),
        audio: FlashcardAudioResponseDTO? = null
    ) = FlashcardResponseDTO(
        id = id,
        deckId = deckId,
        front = "Frente",
        back = "Verso",
        dueDate = dueDate,
        intervalDays = 1,
        easeFactor = 2.5,
        repetitions = 0,
        lastReviewedAt = null,
        audio = audio
    )

    private fun deck(
        id: UUID = UUID.randomUUID(),
        cards: List<FlashcardResponseDTO> = listOf(card(deckId = id))
    ) = FlashcardDeckResponseDTO(
        id = id,
        name = "Baralho",
        description = "Descrição",
        cards = cards,
        dueCount = cards.size.toLong()
    )

    @Test
    fun `decks returns paged decks with navigation links`() {
        val deck = deck()
        val page = PageImpl(listOf(deck), PageRequest.of(1, 20), 65L)
        Mockito.`when`(flashcardService.findAllDecks(1, 20)).thenReturn(page)

        val body = controller.decks(1, 20).body!!

        assertThat(body.message).isEqualTo("Find all flashcard decks successfully")
        assertThat(body.data!!.total).isEqualTo(65L)
        assertThat(body.data!!.page).isEqualTo(1)
        assertThat(body.data!!.size).isEqualTo(20)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.links)
            .containsEntry("self", "/flashcards/decks?page=1&size=20")
            .containsEntry("next", "/flashcards/decks?page=2&size=20")
            .containsEntry("prev", "/flashcards/decks?page=0&size=20")
        Mockito.verify(flashcardService).findAllDecks(1, 20)
    }

    @Test
    fun `deck returns deck with links`() {
        val id = UUID.randomUUID()
        val deck = deck(id)
        Mockito.`when`(flashcardService.findDeck(id)).thenReturn(deck)

        val body = controller.deck(id).body!!

        assertThat(body.message).isEqualTo("Flashcard deck find successfully")
        assertThat(body.data.id).isEqualTo(id)
        assertThat(body.links).containsEntry("self", "/flashcards/decks/$id")
        Mockito.verify(flashcardService).findDeck(id)
    }

    @Test
    fun `createDeck uses generated id in links`() {
        val request = FlashcardDeckRequestDTO("Novo", "Descrição")
        val deck = deck()
        Mockito.`when`(flashcardService.addDeck(request)).thenReturn(deck)

        val body = controller.createDeck(request).body!!

        assertThat(body.message).isEqualTo("Flashcard deck successfully created")
        assertThat(body.data.id).isEqualTo(deck.id)
        assertThat(body.links).containsEntry("self", "/flashcards/decks/${deck.id}")
        Mockito.verify(flashcardService).addDeck(request)
    }

    @Test
    fun `updateDeck uses path id in links`() {
        val id = UUID.randomUUID()
        val request = FlashcardDeckRequestDTO("Atualizado", null)
        val deck = deck(id)
        Mockito.`when`(flashcardService.updateDeck(id, request)).thenReturn(deck)

        val body = controller.updateDeck(id, request).body!!

        assertThat(body.message).isEqualTo("Flashcard deck successfully updated")
        assertThat(body.data.id).isEqualTo(deck.id)
        assertThat(body.links).containsEntry("self", "/flashcards/decks/$id")
        Mockito.verify(flashcardService).updateDeck(id, request)
    }

    @Test
    fun `deleteDeck returns message and links`() {
        val id = UUID.randomUUID()

        val body = controller.deleteDeck(id).body!!

        assertThat(body.message).isEqualTo("Flashcard deck successfully deleted")
        assertThat(body.data).isNull()
        assertThat(body.links)
            .containsEntry("self", "/flashcards/decks/$id")
            .containsEntry("edit", "/flashcards/decks/$id")
            .containsEntry("delete", "/flashcards/decks/$id")
        Mockito.verify(flashcardService).deleteDeck(id)
    }

    @Test
    fun `cards returns paged cards for deck with nested base url`() {
        val deckId = UUID.randomUUID()
        val card = card(deckId = deckId)
        val page = PageImpl(listOf(card), PageRequest.of(0, 200), 1L)
        Mockito.`when`(flashcardService.findCards(deckId, 0, 200)).thenReturn(page)

        val body = controller.cards(deckId, 0, 200).body!!

        assertThat(body.message).isEqualTo("Find all flashcards successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.links)
            .containsEntry("self", "/flashcards/decks/$deckId/cards?page=0&size=200")
        Mockito.verify(flashcardService).findCards(deckId, 0, 200)
    }

    @Test
    fun `due delegates exact until date and returns paged cards`() {
        val until = Date(1_700_000_100_000)
        val card = card()
        val page = PageImpl(listOf(card), PageRequest.of(0, 200), 1L)
        Mockito.`when`(flashcardService.findDue(until, 0, 200)).thenReturn(page)

        val body = controller.due(until, 0, 200).body!!

        assertThat(body.message).isEqualTo("Find due flashcards successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        assertThat(body.links).containsEntry("self", "/flashcards/due?page=0&size=200")
        Mockito.verify(flashcardService).findDue(until, 0, 200)
    }

    @Test
    fun `due with null until uses current date`() {
        val card = card()
        val page = PageImpl(listOf(card), PageRequest.of(0, 200), 1L)
        val serviceWithAnswer = Mockito.mock(
            FlashcardService::class.java,
            object : Answer<Any?> {
                override fun answer(invocation: InvocationOnMock): Any? =
                    if (invocation.method.name == "findDue") page else null
            }
        )
        val localController = FlashcardsController(serviceWithAnswer)
        val before = Date()

        val body = localController.due(null, 0, 200).body!!

        val after = Date()
        assertThat(body.message).isEqualTo("Find due flashcards successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        val invocation = Mockito.mockingDetails(serviceWithAnswer).invocations
            .single { it.method.name == "findDue" }
        val dueArgument = invocation.arguments[0] as Date
        assertThat(invocation.arguments[1]).isEqualTo(0)
        assertThat(invocation.arguments[2]).isEqualTo(200)
        assertThat(dueArgument.time).isBetween(before.time, after.time)
    }

    @Test
    fun `createCard uses generated card id and cards base url in links`() {
        val deckId = UUID.randomUUID()
        val request = FlashcardRequestDTO("Frente", "Verso")
        val card = card(deckId = deckId)
        Mockito.`when`(flashcardService.addCard(deckId, request)).thenReturn(card)

        val body = controller.createCard(deckId, request).body!!

        assertThat(body.message).isEqualTo("Flashcard successfully created")
        assertThat(body.data.id).isEqualTo(card.id)
        assertThat(body.links).containsEntry("self", "/flashcards/cards/${card.id}")
        Mockito.verify(flashcardService).addCard(deckId, request)
    }

    @Test
    fun `updateCard uses path id in links`() {
        val id = UUID.randomUUID()
        val request = FlashcardRequestDTO("Nova frente", "Novo verso", null)
        val card = card(UUID.randomUUID())
        Mockito.`when`(flashcardService.updateCard(id, request)).thenReturn(card)

        val body = controller.updateCard(id, request).body!!

        assertThat(body.message).isEqualTo("Flashcard successfully updated")
        assertThat(body.data.id).isEqualTo(card.id)
        assertThat(body.links).containsEntry("self", "/flashcards/cards/$id")
        Mockito.verify(flashcardService).updateCard(id, request)
    }

    @Test
    fun `reviewCard returns updated card and links`() {
        val id = UUID.randomUUID()
        val request = FlashcardReviewRequestDTO("good")
        val card = card(id)
        Mockito.`when`(flashcardService.reviewCard(id, request)).thenReturn(card)

        val body = controller.reviewCard(id, request).body!!

        assertThat(body.message).isEqualTo("Flashcard successfully reviewed")
        assertThat(body.data.id).isEqualTo(id)
        assertThat(body.links).containsEntry("self", "/flashcards/cards/$id")
        Mockito.verify(flashcardService).reviewCard(id, request)
    }

    @Test
    fun `deleteCard returns message and links`() {
        val id = UUID.randomUUID()

        val body = controller.deleteCard(id).body!!

        assertThat(body.message).isEqualTo("Flashcard successfully deleted")
        assertThat(body.data).isNull()
        assertThat(body.links)
            .containsEntry("self", "/flashcards/cards/$id")
            .containsEntry("edit", "/flashcards/cards/$id")
            .containsEntry("delete", "/flashcards/cards/$id")
        Mockito.verify(flashcardService).deleteCard(id)
    }

    @Test
    fun `http deck routes return envelopes and links`() {
        val id = UUID.randomUUID()
        val deck = deck(id)
        val page = PageImpl(listOf(deck), PageRequest.of(1, 20), 65L)
        Mockito.`when`(flashcardService.findAllDecks(1, 20)).thenReturn(page)
        Mockito.`when`(flashcardService.findDeck(id)).thenReturn(deck)
        val createRequest = FlashcardDeckRequestDTO("Novo", "Descrição")
        Mockito.`when`(flashcardService.addDeck(createRequest)).thenReturn(deck)
        val updateRequest = FlashcardDeckRequestDTO("Atualizado", "Nova")
        Mockito.`when`(flashcardService.updateDeck(id, updateRequest)).thenReturn(deck)
        val client = webClient()

        client.get().uri("/flashcards/decks?page=1&size=20").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all flashcard decks successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/flashcards/decks?page=1&size=20")
            .jsonPath("$.links.next").isEqualTo("/flashcards/decks?page=2&size=20")
            .jsonPath("$.links.prev").isEqualTo("/flashcards/decks?page=0&size=20")

        client.get().uri("/flashcards/decks/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard deck find successfully")
            .jsonPath("$.data.id").isEqualTo(id.toString())

        client.post().uri("/flashcards/decks")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"name":"Novo","description":"Descrição"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard deck successfully created")
            .jsonPath("$.links.self").isEqualTo("/flashcards/decks/${deck.id}")

        client.put().uri("/flashcards/decks/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"name":"Atualizado","description":"Nova"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard deck successfully updated")
            .jsonPath("$.links.self").isEqualTo("/flashcards/decks/$id")

        client.delete().uri("/flashcards/decks/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard deck successfully deleted")
            .jsonPath("$.links.self").isEqualTo("/flashcards/decks/$id")

        Mockito.verify(flashcardService).findAllDecks(1, 20)
        Mockito.verify(flashcardService).findDeck(id)
        Mockito.verify(flashcardService).addDeck(createRequest)
        Mockito.verify(flashcardService).updateDeck(id, updateRequest)
        Mockito.verify(flashcardService).deleteDeck(id)
    }

    @Test
    fun `http card routes return envelopes and links`() {
        val deckId = UUID.randomUUID()
        val id = UUID.randomUUID()
        val card = card(id = UUID.randomUUID(), deckId = deckId)
        val page = PageImpl(listOf(card), PageRequest.of(0, 200), 1L)
        Mockito.`when`(flashcardService.findCards(deckId, 0, 200)).thenReturn(page)
        val createRequest = FlashcardRequestDTO("Frente", "Verso")
        Mockito.`when`(flashcardService.addCard(deckId, createRequest)).thenReturn(card)
        val updateRequest = FlashcardRequestDTO("Nova frente", "Novo verso", null)
        Mockito.`when`(flashcardService.updateCard(id, updateRequest)).thenReturn(card)
        val reviewRequest = FlashcardReviewRequestDTO("good")
        Mockito.`when`(flashcardService.reviewCard(id, reviewRequest)).thenReturn(card)
        val client = webClient()

        client.get().uri("/flashcards/decks/$deckId/cards?page=0&size=200").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all flashcards successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/flashcards/decks/$deckId/cards?page=0&size=200")

        client.post().uri("/flashcards/decks/$deckId/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"front":"Frente","back":"Verso"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully created")
            .jsonPath("$.links.self").isEqualTo("/flashcards/cards/${card.id}")

        client.put().uri("/flashcards/cards/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"front":"Nova frente","back":"Novo verso"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully updated")
            .jsonPath("$.links.self").isEqualTo("/flashcards/cards/$id")

        client.post().uri("/flashcards/cards/$id/review")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"quality":"good"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully reviewed")
            .jsonPath("$.links.self").isEqualTo("/flashcards/cards/$id")

        client.delete().uri("/flashcards/cards/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully deleted")
            .jsonPath("$.links.self").isEqualTo("/flashcards/cards/$id")

        Mockito.verify(flashcardService).findCards(deckId, 0, 200)
        Mockito.verify(flashcardService).addCard(deckId, createRequest)
        Mockito.verify(flashcardService).updateCard(id, updateRequest)
        Mockito.verify(flashcardService).reviewCard(id, reviewRequest)
        Mockito.verify(flashcardService).deleteCard(id)
    }

    @Test
    fun `http due without until uses current date`() {
        val card = card()
        val page = PageImpl(listOf(card), PageRequest.of(0, 200), 1L)
        val serviceWithAnswer = Mockito.mock(
            FlashcardService::class.java,
            object : Answer<Any?> {
                override fun answer(invocation: InvocationOnMock): Any? =
                    if (invocation.method.name == "findDue") page else null
            }
        )
        val localController = FlashcardsController(serviceWithAnswer)
        val before = Date()

        webClient(localController).get().uri("/flashcards/due?page=0&size=200").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find due flashcards successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/flashcards/due?page=0&size=200")

        val after = Date()
        val invocation = Mockito.mockingDetails(serviceWithAnswer).invocations
            .single { it.method.name == "findDue" }
        val dueArgument = invocation.arguments[0] as Date
        assertThat(dueArgument.time).isBetween(before.time, after.time)
        assertThat(invocation.arguments[1]).isEqualTo(0)
        assertThat(invocation.arguments[2]).isEqualTo(200)
    }

    @Test
    fun `deleteCardAudio returns message and card links`() {
        val id = UUID.randomUUID()

        val body = controller.deleteCardAudio(id).body!!

        assertThat(body.message).isEqualTo("Flashcard audio successfully removed")
        assertThat(body.data).isNull()
        assertThat(body.links)
            .containsEntry("self", "/flashcards/cards/$id")
            .containsEntry("edit", "/flashcards/cards/$id")
            .containsEntry("delete", "/flashcards/cards/$id")
        Mockito.verify(flashcardService).removeCardAudio(id)
    }

    @Test
    fun `http card audio routes expose nested audio and map validation errors to 400`() {
        val deckId = UUID.randomUUID()
        val id = UUID.randomUUID()
        val audio = FlashcardAudioResponseDTO(
            provider = "GOOGLE_DRIVE",
            fileId = "drive-file-1",
            name = "aula.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 2048
        )
        val createdCard = card(id = id, deckId = deckId, audio = audio)
        val validAudio = FlashcardAudioRequestDTO(
            provider = "GOOGLE_DRIVE",
            fileId = "drive-file-1",
            name = "aula.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 2048
        )
        val invalidAudio = validAudio.copy(name = "video.mp4", mimeType = "video/mp4")
        val validRequest = FlashcardRequestDTO("Frente", "Verso", audio = validAudio)
        val invalidRequest = FlashcardRequestDTO("Frente", "Verso", audio = invalidAudio)
        Mockito.`when`(flashcardService.addCard(deckId, validRequest)).thenReturn(createdCard)
        Mockito.`when`(flashcardService.addCard(deckId, invalidRequest))
            .thenThrow(InvalidRequestException("Audio MIME type must be one of: audio/mpeg"))
        Mockito.`when`(flashcardService.updateCard(id, invalidRequest))
            .thenThrow(InvalidRequestException("Audio MIME type must be one of: audio/mpeg"))
        val client = webClient()

        client.post().uri("/flashcards/decks/$deckId/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"front":"Frente","back":"Verso","audio":{
                  "provider":"GOOGLE_DRIVE","fileId":"drive-file-1","name":"aula.mp3",
                  "mimeType":"audio/mpeg","sizeBytes":2048
                }}
                """.trimIndent()
            )
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully created")
            .jsonPath("$.data.audio.provider").isEqualTo("GOOGLE_DRIVE")
            .jsonPath("$.data.audio.fileId").isEqualTo("drive-file-1")
            .jsonPath("$.data.audio.name").isEqualTo("aula.mp3")
            .jsonPath("$.data.audio.mimeType").isEqualTo("audio/mpeg")
            .jsonPath("$.data.audio.sizeBytes").isEqualTo(2048)

        client.post().uri("/flashcards/decks/$deckId/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"front":"Frente","back":"Verso","audio":{
                  "provider":"GOOGLE_DRIVE","fileId":"drive-file-1","name":"video.mp4",
                  "mimeType":"video/mp4","sizeBytes":2048
                }}
                """.trimIndent()
            )
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message").isEqualTo("Audio MIME type must be one of: audio/mpeg")

        client.put().uri("/flashcards/cards/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """
                {"front":"Frente","back":"Verso","audio":{
                  "provider":"GOOGLE_DRIVE","fileId":"drive-file-1","name":"video.mp4",
                  "mimeType":"video/mp4","sizeBytes":2048
                }}
                """.trimIndent()
            )
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message").isEqualTo("Audio MIME type must be one of: audio/mpeg")

        client.delete().uri("/flashcards/cards/$id/audio").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard audio successfully removed")
            .jsonPath("$.links.self").isEqualTo("/flashcards/cards/$id")

        Mockito.verify(flashcardService).removeCardAudio(id)
    }

    @Test
    fun `http update card without audio deserializes audio as null`() {
        val id = UUID.randomUUID()
        val card = card(id = id)
        val expectedRequest = FlashcardRequestDTO("Nova frente", "Novo verso")
        Mockito.`when`(flashcardService.updateCard(id, expectedRequest)).thenReturn(card)
        val client = webClient()

        client.put().uri("/flashcards/cards/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"front":"Nova frente","back":"Novo verso"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Flashcard successfully updated")

        Mockito.verify(flashcardService).updateCard(id, expectedRequest)
        assertThat(expectedRequest.audio).isNull()
    }
}
