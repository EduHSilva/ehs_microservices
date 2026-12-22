package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.ProjectLinks
import com.edu.silva.study.domain.dto.requests.ProjectRequestDTO
import com.edu.silva.study.domain.entities.Projects
import com.edu.silva.study.domain.entities.ProjectStage
import com.edu.silva.study.domain.entities.ProjectVersion
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.ProjectRepository
import com.edu.silva.study.services.ProjectProgressService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.util.Date
import java.util.Optional
import java.util.UUID

class ProjectServiceImplTest {

    private lateinit var repository: ProjectRepository
    private lateinit var progressService: ProjectProgressService
    private lateinit var service: ProjectServiceImpl
    private lateinit var user: UUID

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(ProjectRepository::class.java)
        progressService = Mockito.mock(ProjectProgressService::class.java)
        service = ProjectServiceImpl(repository, progressService)
        user = UUID.randomUUID()
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun project(
        title: String,
        status: ProjectStatus,
        advisor: String? = null,
        link: String? = null
    ): Projects = Projects(
        id = UUID.randomUUID(),
        title = title,
        status = status,
        advisor = advisor,
        link = link,
        userId = user
    )

    @Test
    fun `findAll orders by status group and title then paginates`() {
        val done = project("A", ProjectStatus.DONE)
        val waitingZ = project("Z", ProjectStatus.WAITING)
        val working = project("M", ProjectStatus.WORKING)
        val waitingB = project("B", ProjectStatus.WAITING)
        val sort = Sort.by(Sort.Direction.ASC, "title")
        Mockito.`when`(repository.findAllByUserId(user, sort))
            .thenReturn(listOf(done, waitingZ, working, waitingB))
        val firstPage = listOf(waitingB, waitingZ)
        val secondPage = listOf(working, done)
        Mockito.`when`(progressService.progressByProject(firstPage))
            .thenReturn(mapOf(waitingB.id!! to 10, waitingZ.id!! to 20))
        Mockito.`when`(progressService.progressByProject(secondPage))
            .thenReturn(mapOf(working.id!! to 30))

        val page0 = service.findAll(0, 2)

        assertThat(page0.totalElements).isEqualTo(4)
        assertThat(page0.content.map { it.title }).containsExactly("B", "Z")
        assertThat(page0.content.map { it.progress }).containsExactly(10, 20)

        val page1 = service.findAll(1, 2)

        assertThat(page1.content.map { it.title }).containsExactly("M", "A")
        assertThat(page1.content.map { it.progress }).containsExactly(30, 0)
        assertThat(page1.pageable).isEqualTo(PageRequest.of(1, 2))
    }

    @Test
    fun `findAll returns empty page when there are no projects`() {
        val sort = Sort.by(Sort.Direction.ASC, "title")
        Mockito.`when`(repository.findAllByUserId(user, sort)).thenReturn(emptyList())
        Mockito.`when`(progressService.progressByProject(emptyList())).thenReturn(emptyMap())

        val page = service.findAll(0, 10)

        assertThat(page.totalElements).isZero()
        assertThat(page.content).isEmpty()
    }

    @Test
    fun `findAll uses page beyond the end without failing`() {
        val only = project("Único", ProjectStatus.WORKING)
        val sort = Sort.by(Sort.Direction.ASC, "title")
        Mockito.`when`(repository.findAllByUserId(user, sort)).thenReturn(listOf(only))
        Mockito.`when`(progressService.progressByProject(emptyList())).thenReturn(emptyMap())

        val page = service.findAll(5, 10)

        assertThat(page.totalElements).isEqualTo(1)
        assertThat(page.content).isEmpty()
    }

    @Test
    fun `findById returns mapped project with progress and sorted stages`() {
        val project = project("TCC", ProjectStatus.WORKING, advisor = "Prof. Ana", link = "https://exemplo.com")
        val later = ProjectStage(
            id = UUID.randomUUID(),
            project = project,
            name = "Depois",
            done = true,
            userId = user,
            createdDate = Date(2_000)
        )
        val earlier = ProjectStage(
            id = UUID.randomUUID(),
            project = project,
            name = "Antes",
            done = false,
            userId = user,
            createdDate = Date(1_000)
        )
        val version = ProjectVersion(
            id = UUID.randomUUID(),
            project = project,
            title = "v1",
            userId = user,
            dueDate = null
        )
        project.stages = mutableListOf(later, earlier)
        project.versions = mutableListOf(version)
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(progressService.progressByProject(listOf(project)))
            .thenReturn(mapOf(project.id!! to 42))

        val response = service.findById(project.id)

        assertThat(response.id).isEqualTo(project.id)
        assertThat(response.title).isEqualTo("TCC")
        assertThat(response.status).isEqualTo(ProjectStatus.WORKING)
        assertThat(response.progress).isEqualTo(42)
        assertThat(response.advisor).isEqualTo("Prof. Ana")
        assertThat(response.link).isEqualTo("https://exemplo.com")
        assertThat(response.stages.map { it.name }).containsExactly("Antes", "Depois")
        assertThat(response.stages).allSatisfy { assertThat(it.projectProgress == null).isTrue() }
        assertThat(response.versions).hasSize(1)
        assertThat(response.versions.first().dueDate).isNotNull()
    }

    @Test
    fun `findById maps empty advisor and link to empty strings`() {
        val project = project("Sem dados", ProjectStatus.WAITING)
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(progressService.progressByProject(listOf(project))).thenReturn(emptyMap())

        val response = service.findById(project.id)

        assertThat(response.advisor).isEmpty()
        assertThat(response.link).isEmpty()
        assertThat(response.progress).isZero()
        assertThat(response.stages).isEmpty()
        assertThat(response.versions).isEmpty()
    }

    @Test
    fun `findById rejects null id`() {
        assertThatThrownBy { service.findById(null) }
            .isInstanceOf(EntityNotFoundException::class.java)
            .hasMessageContaining("Project")
    }

    @Test
    fun `findById rejects project from another user`() {
        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())

        assertThatThrownBy { service.findById(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
            .hasMessageContaining(id.toString())
    }

    @Test
    fun `add requires request`() {
        assertThatThrownBy { service.add(null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project request is required")
    }

    @Test
    fun `add normalizes link and defaults status to waiting`() {
        val saved = mutableListOf<Projects>()
        Mockito.`when`(repository.save(Mockito.any(Projects::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Projects
            entity.id = UUID.randomUUID()
            saved.add(entity)
            entity
        }

        val response = service.add(
            ProjectRequestDTO(title = "Curso", advisor = "Mentor", link = "udemy.com/curso")
        )

        assertThat(response.id).isNotNull()
        assertThat(response.title).isEqualTo("Curso")
        assertThat(response.status).isEqualTo(ProjectStatus.WAITING)
        assertThat(response.progress).isZero()
        assertThat(response.advisor).isEqualTo("Mentor")
        assertThat(response.link).isEqualTo("https://udemy.com/curso")
        assertThat(saved).hasSize(1)
        assertThat(saved.first().userId).isEqualTo(user)
        assertThat(saved.first().link).isEqualTo("https://udemy.com/curso")
    }

    @Test
    fun `add keeps provided status and converts blank link to null`() {
        Mockito.`when`(repository.save(Mockito.any(Projects::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Projects
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(
            ProjectRequestDTO(title = "Curso", status = ProjectStatus.DONE, link = "   ")
        )

        assertThat(response.status).isEqualTo(ProjectStatus.DONE)
        assertThat(response.link).isEmpty()
        val captor = ArgumentCaptor.forClass(Projects::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.link).isNull()
    }

    @Test
    fun `add rejects link longer than max length`() {
        val longLink = "https://" + "a".repeat(ProjectLinks.MAX_LENGTH)

        assertThatThrownBy { service.add(ProjectRequestDTO(title = "Curso", link = longLink)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("${ProjectLinks.MAX_LENGTH}")

        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Projects::class.java))
    }

    @Test
    fun `update changes fields and preserves link when request link is null`() {
        val project = project("Antigo", ProjectStatus.WORKING, advisor = "Antigo", link = "https://atual.com")
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(repository.save(project)).thenReturn(project)
        Mockito.`when`(progressService.progressByProject(listOf(project)))
            .thenReturn(mapOf(project.id!! to 55))

        val response = service.update(
            project.id,
            ProjectRequestDTO(title = "Novo", status = ProjectStatus.DONE, advisor = null, link = null)
        )

        assertThat(project.title).isEqualTo("Novo")
        assertThat(project.status).isEqualTo(ProjectStatus.DONE)
        assertThat(project.advisor).isNull()
        assertThat(project.link).isEqualTo("https://atual.com")
        assertThat(response.title).isEqualTo("Novo")
        assertThat(response.advisor).isEmpty()
        assertThat(response.link).isEqualTo("https://atual.com")
        assertThat(response.progress).isEqualTo(55)
    }

    @Test
    fun `update with empty link clears it and null status keeps current status`() {
        val project = project("Projeto", ProjectStatus.WORKING, link = "https://antigo.com")
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(repository.save(project)).thenReturn(project)
        Mockito.`when`(progressService.progressByProject(listOf(project))).thenReturn(emptyMap())

        val response = service.update(project.id, ProjectRequestDTO(title = "Projeto", link = ""))

        assertThat(project.status).isEqualTo(ProjectStatus.WORKING)
        assertThat(project.link).isNull()
        assertThat(response.link).isEmpty()
    }

    @Test
    fun `update normalizes new link`() {
        val project = project("Projeto", ProjectStatus.WAITING)
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(repository.save(project)).thenReturn(project)
        Mockito.`when`(progressService.progressByProject(listOf(project))).thenReturn(emptyMap())

        val response = service.update(
            project.id,
            ProjectRequestDTO(title = "Projeto", link = "  exemplo.com/cursos  ")
        )

        assertThat(response.link).isEqualTo("https://exemplo.com/cursos")
    }

    @Test
    fun `update requires request and existing project`() {
        assertThatThrownBy { service.update(UUID.randomUUID(), null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project request is required")

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(id, ProjectRequestDTO(title = "x")) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `update rejects link longer than max length`() {
        val project = project("Projeto", ProjectStatus.WAITING)
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))

        assertThatThrownBy {
            service.update(project.id, ProjectRequestDTO(title = "Projeto", link = "b".repeat(ProjectLinks.MAX_LENGTH + 1)))
        }.isInstanceOf(InvalidRequestException::class.java)

        Mockito.verify(repository, Mockito.never()).save(project)
    }

    @Test
    fun `delete removes project of current user`() {
        val project = project("Projeto", ProjectStatus.WAITING)
        Mockito.`when`(repository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))

        service.delete(project.id)

        Mockito.verify(repository).delete(project)
    }

    @Test
    fun `delete rejects null id and missing project`() {
        assertThatThrownBy { service.delete(null) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.delete(id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).delete(Mockito.any(Projects::class.java))
    }
}
