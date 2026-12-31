package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.FolderRequestDTO
import com.edu.silva.study.domain.entities.Folder
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.FolderRepository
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

class FoldersServiceImplTest {

    private lateinit var repository: FolderRepository
    private lateinit var service: FoldersServiceImpl
    private lateinit var user: UUID

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(FolderRepository::class.java)
        service = FoldersServiceImpl(repository)
        user = UUID.randomUUID()
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun folderWithNotes(): Folder {
        val folder = Folder(id = UUID.randomUUID(), name = "Estudos", userId = user)
        val note = Notes(
            id = UUID.randomUUID(),
            title = "Nota 1",
            content = "Conteúdo 1",
            folder = folder,
            userId = user
        )
        folder.notes = mutableListOf(note)
        return folder
    }

    @Test
    fun `findAll returns page with notes mapped`() {
        val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdDate"))
        val folder = folderWithNotes()
        Mockito.`when`(repository.findAllByUserIdAndParentIsNull(user, pageable))
            .thenReturn(PageImpl(listOf(folder), pageable, 1))

        val page = service.findAll(0, 10)

        assertThat(page.totalElements).isEqualTo(1)
        assertThat(page.content).hasSize(1)
        val response = page.content.first()
        assertThat(response.id).isEqualTo(folder.id)
        assertThat(response.name).isEqualTo("Estudos")
        assertThat(response.notes).hasSize(1)
        assertThat(response.notes.first().id).isEqualTo(folder.notes.first().id)
        assertThat(response.notes.first().folderId).isEqualTo(folder.id)
        assertThat(response.notes.first().title).isEqualTo("Nota 1")
        assertThat(response.parentId).isNull()
        assertThat(response.subfolders).isEmpty()
    }

    @Test
    fun `findAll maps subfolders nested under root folders`() {
        val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdDate"))
        val parent = folderWithNotes()
        val child = Folder(id = UUID.randomUUID(), name = "Subpasta", userId = user, parent = parent)
        child.notes = mutableListOf(
            Notes(id = UUID.randomUUID(), title = "Nota da subpasta", content = "Conteúdo", folder = child, userId = user)
        )
        parent.subfolders = mutableListOf(child)
        Mockito.`when`(repository.findAllByUserIdAndParentIsNull(user, pageable))
            .thenReturn(PageImpl(listOf(parent), pageable, 1))

        val response = service.findAll(0, 10).content.first()

        assertThat(response.parentId).isNull()
        assertThat(response.subfolders).hasSize(1)
        val sub = response.subfolders.first()
        assertThat(sub.parentId).isEqualTo(parent.id)
        assertThat(sub.name).isEqualTo("Subpasta")
        assertThat(sub.notes).hasSize(1)
        assertThat(sub.notes.first().folderId).isEqualTo(child.id)
        assertThat(sub.subfolders).isEmpty()
    }

    @Test
    fun `findById maps folder and rejects null or missing`() {
        val folder = folderWithNotes()
        Mockito.`when`(repository.findByIdAndUserId(folder.id!!, user)).thenReturn(Optional.of(folder))

        val response = service.findById(folder.id)

        assertThat(response.name).isEqualTo("Estudos")
        assertThat(response.notes).hasSize(1)

        assertThatThrownBy { service.findById(null) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.findById(missing) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `add creates folder for current user`() {
        Mockito.`when`(repository.save(Mockito.any(Folder::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Folder
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(FolderRequestDTO("Faculdade"))

        assertThat(response.id).isNotNull()
        assertThat(response.name).isEqualTo("Faculdade")
        assertThat(response.notes).isEmpty()
        val captor = ArgumentCaptor.forClass(Folder::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
    }

    @Test
    fun `add creates subfolder under root folder of current user`() {
        val parent = Folder(id = UUID.randomUUID(), name = "Faculdade", userId = user)
        Mockito.`when`(repository.findByIdAndUserId(parent.id!!, user)).thenReturn(Optional.of(parent))
        Mockito.`when`(repository.save(Mockito.any(Folder::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Folder
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(FolderRequestDTO("Cálculo", parentId = parent.id))

        assertThat(response.name).isEqualTo("Cálculo")
        assertThat(response.parentId).isEqualTo(parent.id)
        val captor = ArgumentCaptor.forClass(Folder::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.parent).isSameAs(parent)
    }

    @Test
    fun `add rejects subfolder inside another subfolder`() {
        val root = Folder(id = UUID.randomUUID(), name = "Faculdade", userId = user)
        val child = Folder(id = UUID.randomUUID(), name = "Cálculo", userId = user, parent = root)
        Mockito.`when`(repository.findByIdAndUserId(child.id!!, user)).thenReturn(Optional.of(child))

        assertThatThrownBy { service.add(FolderRequestDTO("Mais um nível", parentId = child.id)) }
            .isInstanceOf(InvalidRequestException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Folder::class.java))
    }

    @Test
    fun `add rejects missing parent folder`() {
        val missing = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())

        assertThatThrownBy { service.add(FolderRequestDTO("Subpasta", parentId = missing)) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Folder::class.java))
    }

    @Test
    fun `update changes folder name`() {
        val folder = folderWithNotes()
        Mockito.`when`(repository.findByIdAndUserId(folder.id!!, user)).thenReturn(Optional.of(folder))
        Mockito.`when`(repository.save(folder)).thenReturn(folder)

        val response = service.update(folder.id, FolderRequestDTO("Novo nome"))

        assertThat(folder.name).isEqualTo("Novo nome")
        assertThat(response.name).isEqualTo("Novo nome")
    }

    @Test
    fun `update rejects null id and missing folder`() {
        assertThatThrownBy { service.update(null, FolderRequestDTO("x")) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(id, FolderRequestDTO("x")) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Folder::class.java))
    }

    @Test
    fun `delete removes folder of current user`() {
        val folder = folderWithNotes()
        Mockito.`when`(repository.findByIdAndUserId(folder.id!!, user)).thenReturn(Optional.of(folder))

        service.delete(folder.id)

        Mockito.verify(repository).delete(folder)
    }

    @Test
    fun `delete rejects null id and missing folder`() {
        assertThatThrownBy { service.delete(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.delete(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).delete(Mockito.any(Folder::class.java))
    }
}
