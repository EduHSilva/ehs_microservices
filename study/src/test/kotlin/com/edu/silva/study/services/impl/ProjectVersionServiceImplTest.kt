package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.ProjectVersionRequestDTO
import com.edu.silva.study.domain.entities.Projects
import com.edu.silva.study.domain.entities.ProjectVersion
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.ProjectRepository
import com.edu.silva.study.repositories.ProjectVersionRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.util.Date
import java.util.Optional
import java.util.UUID

class ProjectVersionServiceImplTest {

    private lateinit var repository: ProjectVersionRepository
    private lateinit var projectRepository: ProjectRepository
    private lateinit var service: ProjectVersionServiceImpl
    private lateinit var user: UUID
    private lateinit var project: Projects

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(ProjectVersionRepository::class.java)
        projectRepository = Mockito.mock(ProjectRepository::class.java)
        service = ProjectVersionServiceImpl(repository, projectRepository)
        user = UUID.randomUUID()
        project = Projects(id = UUID.randomUUID(), title = "Projeto", userId = user, status = ProjectStatus.WORKING)
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    @Test
    fun `add creates version for project of current user`() {
        val due = Date(1_700_000_000_000)
        Mockito.`when`(projectRepository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
        Mockito.`when`(repository.save(Mockito.any(ProjectVersion::class.java))).thenAnswer { invocation ->
            val version = invocation.arguments[0] as ProjectVersion
            version.id = UUID.randomUUID()
            version
        }

        val response = service.add(ProjectVersionRequestDTO(project.id!!, "Proposta", due))

        assertThat(response.id).isNotNull()
        assertThat(response.title).isEqualTo("Proposta")
        assertThat(response.dueDate).isEqualTo(due)
        val captor = org.mockito.ArgumentCaptor.forClass(ProjectVersion::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.project).isSameAs(project)
        assertThat(captor.value.userId).isEqualTo(user)
        assertThat(captor.value.title).isEqualTo("Proposta")
        assertThat(captor.value.dueDate).isEqualTo(due)
    }

    @Test
    fun `add rejects null request missing project and other user project`() {
        assertThatThrownBy { service.add(null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project version request is required")

        val missing = UUID.randomUUID()
        Mockito.`when`(projectRepository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.add(ProjectVersionRequestDTO(missing, "v1", Date())) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(ProjectVersion::class.java))
    }

    @Test
    fun `update changes project title and due date`() {
        val version = ProjectVersion(
            id = UUID.randomUUID(),
            project = project,
            title = "Antiga",
            userId = user,
            dueDate = Date(1_000)
        )
        val newProject = Projects(id = UUID.randomUUID(), title = "Outro", userId = user)
        val newDue = Date(2_000)
        Mockito.`when`(repository.findByIdAndUserId(version.id!!, user)).thenReturn(Optional.of(version))
        Mockito.`when`(projectRepository.findByIdAndUserId(newProject.id!!, user)).thenReturn(Optional.of(newProject))
        Mockito.`when`(repository.save(version)).thenReturn(version)

        val response = service.update(version.id, ProjectVersionRequestDTO(newProject.id!!, "Nova", newDue))

        assertThat(version.project).isSameAs(newProject)
        assertThat(version.title).isEqualTo("Nova")
        assertThat(version.dueDate).isEqualTo(newDue)
        assertThat(response.title).isEqualTo("Nova")
        assertThat(response.dueDate).isEqualTo(newDue)
    }

    @Test
    fun `update rejects invalid input and missing entities`() {
        assertThatThrownBy { service.update(UUID.randomUUID(), null) }
            .isInstanceOf(InvalidRequestException::class.java)

        assertThatThrownBy { service.update(null, ProjectVersionRequestDTO(project.id!!, "v", Date())) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val versionId = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(versionId, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(versionId, ProjectVersionRequestDTO(project.id!!, "v", Date())) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val version = ProjectVersion(id = UUID.randomUUID(), project = project, title = "v", userId = user)
        Mockito.`when`(repository.findByIdAndUserId(version.id!!, user)).thenReturn(Optional.of(version))
        val missingProject = UUID.randomUUID()
        Mockito.`when`(projectRepository.findByIdAndUserId(missingProject, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(version.id, ProjectVersionRequestDTO(missingProject, "v", Date())) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(version)
    }
}
