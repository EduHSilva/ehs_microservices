package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.requests.FocusRequestDTO
import com.edu.silva.study.domain.dto.requests.FolderRequestDTO
import com.edu.silva.study.domain.dto.requests.NoteRequestDTO
import com.edu.silva.study.domain.dto.responses.FocusResponseDTO
import com.edu.silva.study.domain.dto.responses.FolderResponseDTO
import com.edu.silva.study.domain.dto.responses.NoteResponseDTO
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.FocusService
import com.edu.silva.study.services.FoldersService
import com.edu.silva.study.services.NotesService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.UUID

class NotesFoldersFocusControllersTest {

    private lateinit var notesService: NotesService
    private lateinit var foldersService: FoldersService
    private lateinit var focusService: FocusService
    private lateinit var notesController: NotesController
    private lateinit var foldersController: FoldersController
    private lateinit var focusController: FocusController

    @BeforeEach
    fun setUp() {
        notesService = Mockito.mock(NotesService::class.java)
        foldersService = Mockito.mock(FoldersService::class.java)
        focusService = Mockito.mock(FocusService::class.java)
        notesController = NotesController(notesService)
        foldersController = FoldersController(foldersService)
        focusController = FocusController(focusService)
    }

    @AfterEach
    fun tearDown() {
        RequestTimeZone.clear()
    }

    private fun webClient(): RestTestClient {
        val builder = MockMvcBuilders.standaloneSetup(
            notesController,
            foldersController,
            focusController
        )
        builder.setControllerAdvice(GlobalExceptionsHandler())
        return RestTestClient.bindTo(builder.build()).build()
    }

    private fun noteResponse(
        id: UUID = UUID.randomUUID(),
        folderId: UUID? = null
    ) = NoteResponseDTO(
        id = id,
        folderId = folderId,
        title = "Título da nota",
        content = "Conteúdo da nota"
    )

    private fun folderResponse(id: UUID = UUID.randomUUID()) = FolderResponseDTO(
        id = id,
        name = "Pasta",
        notes = arrayListOf(noteResponse(folderId = id))
    )

    private fun focusResponse(
        id: UUID = UUID.randomUUID(),
        completedAt: Date? = Date(1_700_000_000_000)
    ) = FocusResponseDTO(
        id = id,
        minutes = 25,
        title = "Estudo",
        completedAt = completedAt
    )

    @Test
    fun `notes get returns paged notes with links`() {
        val page = PageImpl(listOf(noteResponse()), PageRequest.of(0, 10), 1L)
        Mockito.`when`(notesService.findAll(0, 10)).thenReturn(page)

        val body = notesController.get(0, 10).body!!

        assertThat(body.message).isEqualTo("Find all notes successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        assertThat(body.data!!.page).isEqualTo(0)
        assertThat(body.data!!.size).isEqualTo(10)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.links).containsEntry("self", "/notes?page=0&size=10")
        Mockito.verify(notesService).findAll(0, 10)
    }

    @Test
    fun `notes one returns note with entity links`() {
        val id = UUID.randomUUID()
        val note = noteResponse(id)
        Mockito.`when`(notesService.findById(id)).thenReturn(note)

        val body = notesController.one(id).body!!

        assertThat(body.message).isEqualTo("Note find successfully")
        assertThat(body.data!!.id).isEqualTo(id)
        assertThat(body.links).containsEntry("self", "/notes/$id")
        Mockito.verify(notesService).findById(id)
    }

    @Test
    fun `notes save uses generated note id in links`() {
        val folderId = UUID.randomUUID()
        val pathId = UUID.randomUUID()
        val request = NoteRequestDTO(title = "T", content = "C", folderId = folderId)
        val note = noteResponse(id = UUID.randomUUID(), folderId = folderId)
        Mockito.`when`(notesService.add(pathId, request)).thenReturn(note)

        val body = notesController.save(request, pathId).body!!

        assertThat(body.message).isEqualTo("Note successfully updated")
        assertThat(body.data!!.id).isEqualTo(note.id)
        assertThat(body.links).containsEntry("self", "/notes/${note.id}")
        Mockito.verify(notesService).add(pathId, request)
    }

    @Test
    fun `notes update returns note with links based on path id`() {
        val id = UUID.randomUUID()
        val request = NoteRequestDTO(title = "Novo", content = "Conteúdo")
        val note = noteResponse(id = id)
        Mockito.`when`(notesService.update(id, request)).thenReturn(note)

        val body = notesController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Note successfully updated")
        assertThat(body.data!!.id).isEqualTo(note.id)
        assertThat(body.links).containsEntry("self", "/notes/$id")
        Mockito.verify(notesService).update(id, request)
    }

    @Test
    fun `notes delete returns message with links`() {
        val id = UUID.randomUUID()

        val body = notesController.delete(id).body!!

        assertThat(body.message).isEqualTo("Note successfully deleted")
        assertThat(body.data).isNull()
        assertThat(body.links)
            .containsEntry("self", "/notes/$id")
            .containsEntry("edit", "/notes/$id")
            .containsEntry("delete", "/notes/$id")
        Mockito.verify(notesService).delete(id)
    }

    @Test
    fun `folders get returns paged folders with links`() {
        val folder = folderResponse()
        val page = PageImpl(listOf(folder), PageRequest.of(0, 10), 1L)
        Mockito.`when`(foldersService.findAll(0, 10)).thenReturn(page)

        val body = foldersController.get(0, 10).body!!

        assertThat(body.message).isEqualTo("Find all folders successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.data!!.items!![0]!!.notes).hasSize(1)
        assertThat(body.links).containsEntry("self", "/notes/folders?page=0&size=10")
        Mockito.verify(foldersService).findAll(0, 10)
    }

    @Test
    fun `folders one returns folder with links`() {
        val id = UUID.randomUUID()
        val folder = folderResponse(id)
        Mockito.`when`(foldersService.findById(id)).thenReturn(folder)

        val body = foldersController.one(id).body!!

        assertThat(body.message).isEqualTo("Folder find successfully")
        assertThat(body.data!!.id).isEqualTo(id)
        assertThat(body.links).containsEntry("self", "/notes/folders/$id")
        Mockito.verify(foldersService).findById(id)
    }

    @Test
    fun `folders save returns folder and links using generated id`() {
        val request = FolderRequestDTO("Pasta")
        val folder = folderResponse()
        Mockito.`when`(foldersService.add(request)).thenReturn(folder)

        val body = foldersController.save(request).body!!

        assertThat(body.message).isEqualTo("Folder successfully updated")
        assertThat(body.data!!.id).isEqualTo(folder.id)
        assertThat(body.links).containsEntry("self", "/notes/folders/${folder.id}")
        Mockito.verify(foldersService).add(request)
    }

    @Test
    fun `folders update returns folder and links based on path id`() {
        val id = UUID.randomUUID()
        val request = FolderRequestDTO("Nova Pasta")
        val folder = folderResponse(UUID.randomUUID())
        Mockito.`when`(foldersService.update(id, request)).thenReturn(folder)

        val body = foldersController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Folder successfully updated")
        assertThat(body.data!!.id).isEqualTo(folder.id)
        assertThat(body.links).containsEntry("self", "/notes/folders/$id")
        Mockito.verify(foldersService).update(id, request)
    }

    @Test
    fun `folders delete returns message with links`() {
        val id = UUID.randomUUID()

        val body = foldersController.delete(id).body!!

        assertThat(body.message).isEqualTo("Folder successfully deleted")
        assertThat(body.data).isNull()
        assertThat(body.links).containsEntry("self", "/notes/folders/$id")
        Mockito.verify(foldersService).delete(id)
    }

    @Test
    fun `focus get converts date to start of day in request timezone`() {
        val zone = ZoneId.of("America/Sao_Paulo")
        RequestTimeZone.set(zone.id)
        val date = LocalDate.of(2026, 3, 10)
        val expectedDate = Date.from(date.atStartOfDay(zone).toInstant())
        val focus = focusResponse()
        val page = PageImpl(listOf(focus), PageRequest.of(0, 10), 1L)
        Mockito.`when`(focusService.findAll(expectedDate, 0, 10)).thenReturn(page)

        val body = focusController.get(0, 10, date).body!!

        assertThat(body.message).isEqualTo("Find all sessions successfully")
        assertThat(body.data!!.total).isEqualTo(1L)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.links).containsEntry("self", "/focus?page=0&size=10")
        Mockito.verify(focusService).findAll(expectedDate, 0, 10)
    }

    @Test
    fun `focus get respects a different request timezone`() {
        val zone = ZoneId.of("UTC")
        RequestTimeZone.set(zone.id)
        val date = LocalDate.of(2026, 3, 10)
        val expectedDate = Date.from(date.atStartOfDay(zone).toInstant())
        val page = PageImpl(listOf(focusResponse()), PageRequest.of(0, 5), 1L)
        Mockito.`when`(focusService.findAll(expectedDate, 0, 5)).thenReturn(page)

        val body = focusController.get(0, 5, date).body!!

        assertThat(body.data!!.size).isEqualTo(5)
        Mockito.verify(focusService).findAll(expectedDate, 0, 5)
    }

    @Test
    fun `focus one returns session with links`() {
        val id = UUID.randomUUID()
        val focus = focusResponse(id)
        Mockito.`when`(focusService.findById(id)).thenReturn(focus)

        val body = focusController.one(id).body!!

        assertThat(body.message).isEqualTo("Focus session find successfully")
        assertThat(body.data!!.id).isEqualTo(id)
        assertThat(body.links).containsEntry("self", "/focus/$id")
        Mockito.verify(focusService).findById(id)
    }

    @Test
    fun `focus save returns session and links using generated id`() {
        val request = FocusRequestDTO(minutes = 25, title = "Estudo")
        val focus = focusResponse()
        Mockito.`when`(focusService.add(request)).thenReturn(focus)

        val body = focusController.save(request).body!!

        assertThat(body.message).isEqualTo("Focus session successfully saved")
        assertThat(body.data!!.id).isEqualTo(focus.id)
        assertThat(body.data!!.minutes).isEqualTo(25)
        assertThat(body.links).containsEntry("self", "/focus/${focus.id}")
        Mockito.verify(focusService).add(request)
    }

    @Test
    fun `focus update returns session and links based on path id`() {
        val id = UUID.randomUUID()
        val request = FocusRequestDTO(minutes = 50, title = "Revisão")
        val focus = focusResponse(id)
        Mockito.`when`(focusService.update(id, request)).thenReturn(focus)

        val body = focusController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Focus successfully updated")
        assertThat(body.data!!.id).isEqualTo(focus.id)
        assertThat(body.data!!).isNotNull()
        assertThat(body.links).containsEntry("self", "/focus/$id")
        Mockito.verify(focusService).update(id, request)
    }

    @Test
    fun `http notes routes return envelopes and links`() {
        val id = UUID.randomUUID()
        val note = noteResponse(id = id)
        val page = PageImpl(listOf(note), PageRequest.of(0, 10), 1L)
        Mockito.`when`(notesService.findAll(0, 10)).thenReturn(page)
        Mockito.`when`(notesService.findById(id)).thenReturn(note)
        val createRequest = NoteRequestDTO(title = "T", content = "C")
        Mockito.`when`(notesService.add(id, createRequest)).thenReturn(note)
        val updateRequest = NoteRequestDTO(title = "T2", content = "C2")
        Mockito.`when`(notesService.update(id, updateRequest)).thenReturn(note)
        val client = webClient()

        client.get().uri("/notes?page=0&size=10").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all notes successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/notes?page=0&size=10")

        client.get().uri("/notes/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Note find successfully")
            .jsonPath("$.data.id").isEqualTo(id.toString())

        client.post().uri("/notes/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"title":"T","content":"C"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Note successfully updated")
            .jsonPath("$.links.self").isEqualTo("/notes/${note.id}")

        client.put().uri("/notes/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"title":"T2","content":"C2"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Note successfully updated")
            .jsonPath("$.links.self").isEqualTo("/notes/$id")

        client.delete().uri("/notes/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Note successfully deleted")
            .jsonPath("$.links.self").isEqualTo("/notes/$id")

        Mockito.verify(notesService).findAll(0, 10)
        Mockito.verify(notesService).findById(id)
        Mockito.verify(notesService).add(id, createRequest)
        Mockito.verify(notesService).update(id, updateRequest)
        Mockito.verify(notesService).delete(id)
    }

    @Test
    fun `http folders routes return envelopes and links`() {
        val id = UUID.randomUUID()
        val folder = folderResponse(UUID.randomUUID())
        val page = PageImpl(listOf(folder), PageRequest.of(0, 10), 1L)
        Mockito.`when`(foldersService.findAll(0, 10)).thenReturn(page)
        Mockito.`when`(foldersService.findById(id)).thenReturn(folder)
        val createRequest = FolderRequestDTO("Pasta")
        Mockito.`when`(foldersService.add(createRequest)).thenReturn(folder)
        val updateRequest = FolderRequestDTO("Nova")
        Mockito.`when`(foldersService.update(id, updateRequest)).thenReturn(folder)
        val client = webClient()

        client.get().uri("/notes/folders?page=0&size=10").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all folders successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/notes/folders?page=0&size=10")

        client.get().uri("/notes/folders/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Folder find successfully")
            .jsonPath("$.data.id").isEqualTo(folder.id.toString())

        client.post().uri("/notes/folders")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"name":"Pasta"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Folder successfully updated")
            .jsonPath("$.links.self").isEqualTo("/notes/folders/${folder.id}")

        client.put().uri("/notes/folders/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"name":"Nova"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Folder successfully updated")
            .jsonPath("$.links.self").isEqualTo("/notes/folders/$id")

        client.delete().uri("/notes/folders/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Folder successfully deleted")
            .jsonPath("$.links.self").isEqualTo("/notes/folders/$id")

        Mockito.verify(foldersService).findAll(0, 10)
        Mockito.verify(foldersService).findById(id)
        Mockito.verify(foldersService).add(createRequest)
        Mockito.verify(foldersService).update(id, updateRequest)
        Mockito.verify(foldersService).delete(id)
    }

    @Test
    fun `http focus routes use request timezone and return envelopes`() {
        val zone = ZoneId.of("America/Sao_Paulo")
        RequestTimeZone.set(zone.id)
        val date = LocalDate.of(2026, 3, 10)
        val expectedDate = Date.from(date.atStartOfDay(zone).toInstant())
        val id = UUID.randomUUID()
        val focus = focusResponse(id)
        val page = PageImpl(listOf(focus), PageRequest.of(0, 10), 1L)
        Mockito.`when`(focusService.findAll(expectedDate, 0, 10)).thenReturn(page)
        Mockito.`when`(focusService.findById(id)).thenReturn(focus)
        val createRequest = FocusRequestDTO(minutes = 25, title = "Estudo")
        Mockito.`when`(focusService.add(createRequest)).thenReturn(focus)
        val updateRequest = FocusRequestDTO(minutes = 40, title = "Revisão")
        Mockito.`when`(focusService.update(id, updateRequest)).thenReturn(focus)
        val client = webClient()

        client.get().uri("/focus?date=2026-03-10&page=0&size=10").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all sessions successfully")
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/focus?page=0&size=10")

        client.get().uri("/focus/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Focus session find successfully")
            .jsonPath("$.data.id").isEqualTo(id.toString())

        client.post().uri("/focus")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"minutes":25,"title":"Estudo"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Focus session successfully saved")
            .jsonPath("$.links.self").isEqualTo("/focus/${focus.id}")

        client.put().uri("/focus/$id")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"minutes":40,"title":"Revisão"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Focus successfully updated")
            .jsonPath("$.links.self").isEqualTo("/focus/$id")

        Mockito.verify(focusService).findAll(expectedDate, 0, 10)
        Mockito.verify(focusService).findById(id)
        Mockito.verify(focusService).add(createRequest)
        Mockito.verify(focusService).update(id, updateRequest)
    }

    @Test
    fun `http notes maps missing note to not found`() {
        val id = UUID.randomUUID()
        Mockito.`when`(notesService.findById(id)).thenThrow(EntityNotFoundException("Note", id))
        val client = webClient()

        client.get().uri("/notes/$id").exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.message").isEqualTo("Note não encontrado: $id")
    }

    @Test
    fun `http focus maps invalid request to bad request`() {
        val date = LocalDate.of(2026, 3, 10)
        RequestTimeZone.set("UTC")
        val expectedDate = Date.from(date.atStartOfDay(ZoneId.of("UTC")).toInstant())
        Mockito.`when`(focusService.findAll(expectedDate, 0, 10))
            .thenThrow(InvalidRequestException("data inválida"))
        val client = webClient()

        client.get().uri("/focus?date=2026-03-10&page=0&size=10").exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message").isEqualTo("data inválida")
    }
}
