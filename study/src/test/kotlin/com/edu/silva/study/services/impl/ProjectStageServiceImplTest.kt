package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.ProjectStageBulkRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectStageRequestDTO
import com.edu.silva.study.domain.entities.Projects
import com.edu.silva.study.domain.entities.ProjectStage
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.ProjectRepository
import com.edu.silva.study.repositories.ProjectStageRepository
import com.edu.silva.study.services.ProjectProgressService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import java.util.Optional
import java.util.UUID

class ProjectStageServiceImplTest {

    private lateinit var repository: ProjectStageRepository
    private lateinit var projectRepository: ProjectRepository
    private lateinit var progressService: ProjectProgressService
    private lateinit var service: ProjectStageServiceImpl
    private lateinit var user: UUID
    private lateinit var project: Projects

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(ProjectStageRepository::class.java)
        projectRepository = Mockito.mock(ProjectRepository::class.java)
        progressService = Mockito.mock(ProjectProgressService::class.java)
        service = ProjectStageServiceImpl(repository, projectRepository, progressService)
        user = UUID.randomUUID()
        project = Projects(id = UUID.randomUUID(), title = "Projeto", userId = user, status = ProjectStatus.WORKING)
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun stubProjectFound() {
        Mockito.`when`(projectRepository.findByIdAndUserId(project.id!!, user)).thenReturn(Optional.of(project))
    }

    @Test
    fun `add trims title and sets stage data`() {
        stubProjectFound()
        lateinit var saved: ProjectStage
        Mockito.`when`(repository.save(Mockito.any(ProjectStage::class.java))).thenAnswer { invocation ->
            val stage = invocation.arguments[0] as ProjectStage
            stage.id = UUID.randomUUID()
            saved = stage
            stage
        }
        val existing = ProjectStage(id = UUID.randomUUID(), project = project, name = "Outra", done = false, userId = user)
        Mockito.`when`(repository.findAllByProject_IdAndUserId(project.id!!, user))
            .thenAnswer { listOf(existing, saved) }

        val response = service.add(
            ProjectStageRequestDTO(idProject = project.id!!, title = "  Fase 1  ", done = true)
        )

        assertThat(response.name).isEqualTo("Fase 1")
        assertThat(response.done).isTrue()
        assertThat(saved.name).isEqualTo("Fase 1")
        assertThat(saved.project).isSameAs(project)
        assertThat(saved.userId).isEqualTo(user)
        assertThat(saved.done).isTrue()
        assertThat(response.id).isEqualTo(saved.id)
        assertThat(response.projectProgress).isZero()
    }

    @Test
    fun `add computes progress with stages loaded for user`() {
        stubProjectFound()
        val saved = ProjectStage(
            id = UUID.randomUUID(),
            project = project,
            name = "Fase 1",
            done = true,
            userId = user
        )
        Mockito.`when`(repository.save(Mockito.any(ProjectStage::class.java))).thenAnswer { invocation ->
            val stage = invocation.arguments[0] as ProjectStage
            stage.id = saved.id
            saved
        }
        val otherStage = ProjectStage(id = UUID.randomUUID(), project = project, name = "Fase 2", done = false, userId = user)
        val stages = listOf(saved, otherStage)
        Mockito.`when`(repository.findAllByProject_IdAndUserId(project.id!!, user)).thenReturn(stages)
        Mockito.`when`(progressService.progressOf(project.id!!, stages)).thenReturn(50)

        val response = service.add(ProjectStageRequestDTO(project.id!!, "Fase 1", true))

        assertThat(response.projectProgress).isEqualTo(50)
        Mockito.verify(progressService).progressOf(project.id!!, stages)
    }

    @Test
    fun `add rejects null request blank title and missing project`() {
        assertThatThrownBy { service.add(null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project stage request is required")

        stubProjectFound()
        assertThatThrownBy { service.add(ProjectStageRequestDTO(project.id!!, "   ", false)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project stage title is required")

        val missingProjectId = UUID.randomUUID()
        Mockito.`when`(projectRepository.findByIdAndUserId(missingProjectId, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.add(ProjectStageRequestDTO(missingProjectId, "Fase", false)) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(ProjectStage::class.java))
    }

    @Test
    fun `addMany validates request and batch limits`() {
        assertThatThrownBy { service.addMany(null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Project stage request is required")

        assertThatThrownBy { service.addMany(ProjectStageBulkRequestDTO(project.id!!, emptyList())) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("At least one")

        val tooMany = List(51) { "Fase $it" }
        assertThatThrownBy { service.addMany(ProjectStageBulkRequestDTO(project.id!!, tooMany)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("50")

        Mockito.verify(repository, Mockito.never()).saveAll(Mockito.anyList<ProjectStage>())
    }

    @Test
    fun `addMany trims titles sets user and returns bulk progress`() {
        stubProjectFound()
        var savedStages: List<ProjectStage> = emptyList()
        Mockito.`when`(repository.saveAll(Mockito.anyList<ProjectStage>())).thenAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val stages = invocation.arguments[0] as List<ProjectStage>
            stages.forEach { stage ->
                stage.id = UUID.randomUUID()
                assertThat(stage.userId).isEqualTo(user)
                assertThat(stage.done).isFalse()
            }
            savedStages = stages
            stages
        }
        val allStages = listOf(
            ProjectStage(id = UUID.randomUUID(), project = project, name = "A", done = true, userId = user),
            ProjectStage(id = UUID.randomUUID(), project = project, name = "B", done = false, userId = user)
        )
        Mockito.`when`(repository.findAllByProject_IdAndUserId(project.id!!, user)).thenReturn(allStages)
        Mockito.`when`(progressService.progressOf(project.id!!, allStages)).thenReturn(50)

        val response = service.addMany(
            ProjectStageBulkRequestDTO(project.id!!, listOf("  A  ", "B"))
        )

        assertThat(savedStages.map { it.name }).containsExactly("A", "B")
        assertThat(response!!.stages.map { it.name }).containsExactly("A", "B")
        assertThat(response.stages.map { it.projectProgress }).containsExactly(50, 50)
        assertThat(response.projectProgress).isEqualTo(50)
    }

    @Test
    fun `addMany rejects missing project`() {
        val missing = UUID.randomUUID()
        Mockito.`when`(projectRepository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())

        assertThatThrownBy { service.addMany(ProjectStageBulkRequestDTO(missing, listOf("A"))) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `update moves stage to project and recalculates progress`() {
        val stage = ProjectStage(
            id = UUID.randomUUID(),
            project = project,
            name = "Antiga",
            done = false,
            userId = user
        )
        val newProject = Projects(id = UUID.randomUUID(), title = "Novo", userId = user)
        Mockito.`when`(repository.findByIdAndUserId(stage.id!!, user)).thenReturn(Optional.of(stage))
        Mockito.`when`(projectRepository.findByIdAndUserId(newProject.id!!, user)).thenReturn(Optional.of(newProject))
        Mockito.`when`(repository.save(stage)).thenReturn(stage)
        val stages = listOf(stage)
        Mockito.`when`(repository.findAllByProject_IdAndUserId(newProject.id!!, user)).thenReturn(stages)
        Mockito.`when`(progressService.progressOf(newProject.id!!, stages)).thenReturn(100)

        val response = service.update(
            stage.id,
            ProjectStageRequestDTO(newProject.id!!, "  Nova  ", true)
        )

        assertThat(stage.project).isSameAs(newProject)
        assertThat(stage.name).isEqualTo("Nova")
        assertThat(stage.done).isTrue()
        assertThat(response.name).isEqualTo("Nova")
        assertThat(response.projectProgress).isEqualTo(100)
    }

    @Test
    fun `update rejects invalid input and missing entities`() {
        assertThatThrownBy { service.update(UUID.randomUUID(), null) }
            .isInstanceOf(InvalidRequestException::class.java)

        assertThatThrownBy { service.update(null, ProjectStageRequestDTO(project.id!!, "x", false)) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val stageId = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(stageId, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(stageId, ProjectStageRequestDTO(project.id!!, "x", false)) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val stage = ProjectStage(id = UUID.randomUUID(), project = project, name = "x", userId = user)
        Mockito.`when`(repository.findByIdAndUserId(stage.id!!, user)).thenReturn(Optional.of(stage))
        stubProjectFound()
        assertThatThrownBy { service.update(stage.id, ProjectStageRequestDTO(project.id!!, " ", false)) }
            .isInstanceOf(InvalidRequestException::class.java)
        val missingProject = UUID.randomUUID()
        Mockito.`when`(projectRepository.findByIdAndUserId(missingProject, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(stage.id, ProjectStageRequestDTO(missingProject, "x", false)) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(stage)
    }

    @Test
    fun `add uses current user in repository lookups`() {
        stubProjectFound()
        val saved = ProjectStage(
            id = UUID.randomUUID(),
            project = project,
            name = "Fase",
            done = false,
            userId = user
        )
        Mockito.`when`(repository.save(Mockito.any(ProjectStage::class.java))).thenReturn(saved)
        Mockito.`when`(repository.findAllByProject_IdAndUserId(project.id!!, user))
            .thenReturn(listOf(saved))
        Mockito.`when`(progressService.progressOf(project.id!!, listOf(saved))).thenReturn(0)

        service.add(ProjectStageRequestDTO(project.id!!, "Fase", false))

        val captor = ArgumentCaptor.forClass(ProjectStage::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
        Mockito.verify(projectRepository).findByIdAndUserId(project.id!!, user)
        Mockito.verify(repository).findAllByProject_IdAndUserId(project.id!!, user)
    }
}
