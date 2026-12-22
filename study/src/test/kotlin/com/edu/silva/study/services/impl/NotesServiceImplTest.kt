package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.NoteRequestDTO
import com.edu.silva.study.domain.entities.Folder
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.FolderRepository
import com.edu.silva.study.repositories.NotesRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.util.Optional
import java.util.UUID

class NotesServiceImplTest {

    private lateinit var repository: NotesRepository
    private lateinit var folderRepository: FolderRepository
    private lateinit var service: NotesServiceImpl
    private lateinit var user: UUID

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(NotesRepository::class.java)
        folderRepository = Mockito.mock(FolderRepository::class.java)
        service = NotesServiceImpl(repository, folderRepository)
        user = UUID.randomUUID()
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun note(
        title: String = "Nota",
        content: String = "Conteúdo",
        folder: Folder? = null
    ): Notes = Notes(
        id = UUID.randomUUID(),
        title = title,
        content = content,
        folder = folder,
        userId = user
    )

    private fun folder(name: String = "Pasta"): Folder = Folder(id = UUID.randomUUID(), name = name, userId = user)

    @Test
    fun `findAll queries current user pageable ordered by created date desc`() {
        val pageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "createdDate"))
        val folder = folder()
        val notes = listOf(note("A", "1", folder), note("B", "2"))
        Mockito.`when`(repository.findAllByUserId(user, pageable))
            .thenReturn(PageImpl(notes, pageable, 12))

        val page = service.findAll(1, 5)

        assertThat(page.totalElements).isEqualTo(12)
        assertThat(page.number).isEqualTo(1)
        assertThat(page.size).isEqualTo(5)
        assertThat(page.content).hasSize(2)
        assertThat(page.content[0].title).isEqualTo("A")
        assertThat(page.content[0].folderId).isEqualTo(folder.id)
        assertThat(page.content[1].folderId).isNull()
    }

    @Test
    fun `findById maps note and rejects missing or null id`() {
        val folder = folder()
        val note = note("Título", "Texto", folder)
        Mockito.`when`(repository.findByIdAndUserId(note.id!!, user)).thenReturn(Optional.of(note))

        val response = service.findById(note.id)

        assertThat(response.id).isEqualTo(note.id)
        assertThat(response.title).isEqualTo("Título")
        assertThat(response.content).isEqualTo("Texto")
        assertThat(response.folderId).isEqualTo(folder.id)

        assertThatThrownBy { service.findById(null) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.findById(missing) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `add rejects null request`() {
        assertThatThrownBy { service.add(null, null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Note request is required")
    }

    @Test
    fun `add creates note without folder`() {
        Mockito.`when`(repository.save(Mockito.any(Notes::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Notes
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(null, NoteRequestDTO(title = "Minha nota", content = "Conteúdo"))

        assertThat(response.id).isNotNull()
        assertThat(response.title).isEqualTo("Minha nota")
        assertThat(response.content).isEqualTo("Conteúdo")
        assertThat(response.folderId).isNull()
        val captor = ArgumentCaptor.forClass(Notes::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
        assertThat(captor.value.folder).isNull()
    }

    @Test
    fun `add creates note inside folder of current user`() {
        val folder = folder("Estudos")
        Mockito.`when`(folderRepository.findByIdAndUserId(folder.id!!, user)).thenReturn(Optional.of(folder))
        Mockito.`when`(repository.save(Mockito.any(Notes::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Notes
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(folder.id, NoteRequestDTO("Nota", "Conteúdo"))

        assertThat(response.folderId).isEqualTo(folder.id)
        val captor = ArgumentCaptor.forClass(Notes::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.folder).isSameAs(folder)
        assertThat(captor.value.userId).isEqualTo(user)
    }

    @Test
    fun `add rejects folder that does not belong to current user`() {
        val folderId = UUID.randomUUID()
        Mockito.`when`(folderRepository.findByIdAndUserId(folderId, user)).thenReturn(Optional.empty())

        assertThatThrownBy { service.add(folderId, NoteRequestDTO("Nota", "Conteúdo")) }
            .isInstanceOf(EntityNotFoundException::class.java)
            .hasMessageContaining("Folder")
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Notes::class.java))
    }

    @Test
    fun `update changes title and content preserving folder when folderId is null`() {
        val folder = folder("Antiga")
        val note = note("Antigo", "Texto antigo", folder)
        Mockito.`when`(repository.findByIdAndUserId(note.id!!, user)).thenReturn(Optional.of(note))
        Mockito.`when`(repository.save(note)).thenReturn(note)

        val response = service.update(note.id, NoteRequestDTO("Novo", "Texto novo", null))

        assertThat(note.title).isEqualTo("Novo")
        assertThat(note.content).isEqualTo("Texto novo")
        assertThat(note.folder).isSameAs(folder)
        assertThat(response.title).isEqualTo("Novo")
        assertThat(response.folderId).isEqualTo(folder.id)
    }

    @Test
    fun `update moves note to another folder and rejects missing folder`() {
        val oldFolder = folder("Antiga")
        val newFolder = folder("Nova")
        val note = note("Nota", "Texto", oldFolder)
        Mockito.`when`(repository.findByIdAndUserId(note.id!!, user)).thenReturn(Optional.of(note))
        Mockito.`when`(folderRepository.findByIdAndUserId(newFolder.id!!, user)).thenReturn(Optional.of(newFolder))
        Mockito.`when`(repository.save(note)).thenReturn(note)

        val response = service.update(note.id, NoteRequestDTO("Nota", "Texto", newFolder.id))

        assertThat(note.folder).isSameAs(newFolder)
        assertThat(response.folderId).isEqualTo(newFolder.id)

        val missingFolder = UUID.randomUUID()
        Mockito.`when`(folderRepository.findByIdAndUserId(missingFolder, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(note.id, NoteRequestDTO("Nota", "Texto", missingFolder)) }
            .isInstanceOf(EntityNotFoundException::class.java)
            .hasMessageContaining("Folder")
    }

    @Test
    fun `update rejects null request null id and missing note`() {
        assertThatThrownBy { service.update(UUID.randomUUID(), null) }
            .isInstanceOf(InvalidRequestException::class.java)

        assertThatThrownBy { service.update(null, NoteRequestDTO("t", "c")) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(id, NoteRequestDTO("t", "c")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `delete removes note of current user`() {
        val note = note()
        Mockito.`when`(repository.findByIdAndUserId(note.id!!, user)).thenReturn(Optional.of(note))

        service.delete(note.id)

        Mockito.verify(repository).delete(note)
    }

    @Test
    fun `delete rejects null id and missing note`() {
        assertThatThrownBy { service.delete(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.delete(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).delete(Mockito.any(Notes::class.java))
    }
}
