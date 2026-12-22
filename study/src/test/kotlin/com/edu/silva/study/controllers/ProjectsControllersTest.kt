package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.requests.ProjectRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectStageBulkRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectStageRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectVersionRequestDTO
import com.edu.silva.study.domain.dto.responses.ProjectResponseDTO
import com.edu.silva.study.domain.dto.responses.ProjectStageBulkResponseDTO
import com.edu.silva.study.domain.dto.responses.ProjectStageResponseDTO
import com.edu.silva.study.domain.dto.responses.ProjectVersionResponseDTO
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.ProjectService
import com.edu.silva.study.services.ProjectStageService
import com.edu.silva.study.services.ProjectVersionService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.util.Date
import java.util.UUID

class ProjectsControllersTest {

    private lateinit var projectService: ProjectService
    private lateinit var stageService: ProjectStageService
    private lateinit var versionService: ProjectVersionService
    private lateinit var projectsController: ProjectsController
    private lateinit var stageController: ProjectStageController
    private lateinit var versionController: ProjectVersionController

    @BeforeEach
    fun setUp() {
        projectService = Mockito.mock(ProjectService::class.java)
        stageService = Mockito.mock(ProjectStageService::class.java)
        versionService = Mockito.mock(ProjectVersionService::class.java)
        projectsController = ProjectsController(projectService)
        stageController = ProjectStageController(stageService)
        versionController = ProjectVersionController(versionService)
    }

    private fun webClient(): RestTestClient {
        val builder = MockMvcBuilders.standaloneSetup(
            projectsController,
            stageController,
            versionController
        )
        builder.setControllerAdvice(GlobalExceptionsHandler())
        return RestTestClient.bindTo(builder.build()).build()
    }

    private fun projectResponse(id: UUID = UUID.randomUUID()) = ProjectResponseDTO(
        id = id,
        title = "TCC",
        versions = arrayListOf(),
        stages = arrayListOf(),
        status = ProjectStatus.WORKING,
        progress = 40,
        advisor = "Prof. Silva",
        link = "https://example.com/curso"
    )

    private fun stageResponse(
        id: UUID = UUID.randomUUID(),
        progress: Int? = null
    ) = ProjectStageResponseDTO(
        id = id,
        name = "Etapa 1",
        done = false,
        projectProgress = progress
    )

    private fun versionResponse(
        id: UUID = UUID.randomUUID(),
        dueDate: Date = Date(1_700_000_000_000)
    ) = ProjectVersionResponseDTO(
        id = id,
        title = "Versão 1",
        dueDate = dueDate
    )

    @Test
    fun `projects get returns paged response with pagination links`() {
        val project = projectResponse()
        val page = PageImpl(
            listOf(project),
            PageRequest.of(1, 2),
            5L
        )
        Mockito.`when`(projectService.findAll(1, 2)).thenReturn(page)

        val response = projectsController.get(1, 2)

        assertThat(response.statusCode.value()).isEqualTo(200)
        val body = response.body!!
        assertThat(body.message).isEqualTo("Find all projects successfully")
        assertThat(body.data!!.total).isEqualTo(5L)
        assertThat(body.data!!.page).isEqualTo(1)
        assertThat(body.data!!.size).isEqualTo(2)
        assertThat(body.data!!.items).hasSize(1)
        assertThat(body.data!!.items!![0]!!.id).isEqualTo(project.id)
        assertThat(body.links)
            .containsEntry("self", "/projects?page=1&size=2")
            .containsEntry("next", "/projects?page=2&size=2")
            .containsEntry("prev", "/projects?page=0&size=2")
        Mockito.verify(projectService).findAll(1, 2)
    }

    @Test
    fun `projects get on first empty page only exposes self link`() {
        val page = PageImpl(emptyList<ProjectResponseDTO>(), PageRequest.of(0, 2), 0L)
        Mockito.`when`(projectService.findAll(0, 2)).thenReturn(page)

        val body = projectsController.get(0, 2).body!!

        assertThat(body.data!!).isNotNull()
        assertThat(body.data!!.total).isZero()
        assertThat(body.data!!.items).isEmpty()
        assertThat(body.links).containsEntry("self", "/projects?page=0&size=2")
        assertThat(body.links).doesNotContainKeys("next", "prev")
    }

    @Test
    fun `projects one returns project with entity links`() {
        val id = UUID.randomUUID()
        val project = projectResponse(id)
        Mockito.`when`(projectService.findById(id)).thenReturn(project)

        val body = projectsController.one(id).body!!

        assertThat(body.message).isEqualTo("Project find successfully")
        assertThat(body.data!!.id).isEqualTo(id)
        assertThat(body.links)
            .containsEntry("self", "/projects/$id")
            .containsEntry("edit", "/projects/$id")
            .containsEntry("delete", "/projects/$id")
        Mockito.verify(projectService).findById(id)
    }

    @Test
    fun `projects save returns created project with links based on generated id`() {
        val request = ProjectRequestDTO(title = "TCC", status = ProjectStatus.WAITING)
        val project = projectResponse()
        Mockito.`when`(projectService.add(request)).thenReturn(project)

        val body = projectsController.save(request).body!!

        assertThat(body.message).isEqualTo("Project successfully saved")
        assertThat(body.data!!.id).isEqualTo(project.id)
        assertThat(body.links).containsEntry("self", "/projects/${project.id}")
        Mockito.verify(projectService).add(request)
    }

    @Test
    fun `projects update returns updated project with links based on path id`() {
        val id = UUID.randomUUID()
        val request = ProjectRequestDTO(title = "Novo título")
        val project = projectResponse(UUID.randomUUID())
        Mockito.`when`(projectService.update(id, request)).thenReturn(project)

        val body = projectsController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Project successfully updated")
        assertThat(body.data!!.id).isEqualTo(project.id)
        assertThat(body.links).containsEntry("self", "/projects/$id")
        Mockito.verify(projectService).update(id, request)
    }

    @Test
    fun `projects delete returns simple message without links`() {
        val id = UUID.randomUUID()

        val body = projectsController.delete(id).body!!

        assertThat(body.message).isEqualTo("Project successfully deleted")
        assertThat(body.data).isNull()
        assertThat(body.links).isNull()
        Mockito.verify(projectService).delete(id)
    }

    @Test
    fun `project stage save returns stage with response links`() {
        val projectId = UUID.randomUUID()
        val request = ProjectStageRequestDTO(idProject = projectId, title = "Etapa", done = false)
        val stage = stageResponse(progress = 50)
        Mockito.`when`(stageService.add(request)).thenReturn(stage)

        val body = stageController.save(request).body!!

        assertThat(body.message).isEqualTo("Project stage successfully saved")
        assertThat(body.data!!.id).isEqualTo(stage.id)
        assertThat(body.data!!.projectProgress).isEqualTo(50)
        assertThat(body.links).containsEntry("self", "/project/stage/${stage.id}")
        Mockito.verify(stageService).add(request)
    }

    @Test
    fun `project stage saveMany returns bulk stages and progress without links`() {
        val request = ProjectStageBulkRequestDTO(
            idProject = UUID.randomUUID(),
            titles = listOf("Etapa 1", "Etapa 2")
        )
        val bulk = ProjectStageBulkResponseDTO(
            stages = arrayListOf(stageResponse(progress = 100)),
            projectProgress = 100
        )
        Mockito.`when`(stageService.addMany(request)).thenReturn(bulk)

        val body = stageController.saveMany(request).body!!

        assertThat(body.message).isEqualTo("Project stages successfully saved")
        assertThat(body.data!!.stages).hasSize(1)
        assertThat(body.data!!.projectProgress).isEqualTo(100)
        assertThat(body.links).isNull()
        Mockito.verify(stageService).addMany(request)
    }

    @Test
    fun `project stage update returns stage with links based on path id`() {
        val id = UUID.randomUUID()
        val request = ProjectStageRequestDTO(idProject = UUID.randomUUID(), title = "Etapa", done = true)
        val stage = stageResponse(id = UUID.randomUUID(), progress = 75)
        Mockito.`when`(stageService.update(id, request)).thenReturn(stage)

        val body = stageController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Project stage successfully updated")
        assertThat(body.data!!.id).isEqualTo(stage.id)
        assertThat(body.data!!.projectProgress).isEqualTo(75)
        assertThat(body.links).containsEntry("self", "/project/stage/$id")
        Mockito.verify(stageService).update(id, request)
    }

    @Test
    fun `project version save returns version with links based on generated id`() {
        val request = ProjectVersionRequestDTO(
            idProject = UUID.randomUUID(),
            title = "Versão 1",
            dueDate = Date(1_800_000_000_000)
        )
        val version = versionResponse(dueDate = request.dueDate)
        Mockito.`when`(versionService.add(request)).thenReturn(version)

        val body = versionController.save(request).body!!

        assertThat(body.message).isEqualTo("Project version successfully saved")
        assertThat(body.data!!.id).isEqualTo(version.id)
        assertThat(body.data!!.title).isEqualTo("Versão 1")
        assertThat(body.data!!.dueDate).isEqualTo(request.dueDate)
        assertThat(body.links).containsEntry("self", "/project/version/${version.id}")
        Mockito.verify(versionService).add(request)
    }

    @Test
    fun `project version update returns version with links based on path id`() {
        val id = UUID.randomUUID()
        val request = ProjectVersionRequestDTO(
            idProject = UUID.randomUUID(),
            title = "Versão 2",
            dueDate = Date(1_900_000_000_000)
        )
        val version = versionResponse(id = UUID.randomUUID(), dueDate = request.dueDate)
        Mockito.`when`(versionService.update(id, request)).thenReturn(version)

        val body = versionController.update(request, id).body!!

        assertThat(body.message).isEqualTo("Project version successfully updated")
        assertThat(body.data!!.id).isEqualTo(version.id)
        assertThat(body.links).containsEntry("self", "/project/version/$id")
        Mockito.verify(versionService).update(id, request)
    }

    @Test
    fun `http projects routes return envelopes and links`() {
        val id = UUID.randomUUID()
        val project = projectResponse(id)
        Mockito.`when`(projectService.findById(id)).thenReturn(project)
        val page = PageImpl(listOf(project), PageRequest.of(0, 10), 1L)
        Mockito.`when`(projectService.findAll(0, 10)).thenReturn(page)
        val client = webClient()

        client.get().uri("/projects/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project find successfully")
            .jsonPath("$.data.id").isEqualTo(id.toString())
            .jsonPath("$.links.self").isEqualTo("/projects/$id")

        client.get().uri("/projects?page=0&size=10").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all projects successfully")
            .jsonPath("$.data.page").isEqualTo(0)
            .jsonPath("$.data.items.length()").isEqualTo(1)
            .jsonPath("$.links.self").isEqualTo("/projects?page=0&size=10")

        client.delete().uri("/projects/$id").exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project successfully deleted")

        Mockito.verify(projectService).findById(id)
        Mockito.verify(projectService).findAll(0, 10)
        Mockito.verify(projectService).delete(id)
    }

    @Test
    fun `http projects maps domain exceptions and unexpected errors`() {
        val id = UUID.randomUUID()
        Mockito.`when`(projectService.findById(id))
            .thenThrow(EntityNotFoundException("Project", id))
        val invalidRequest = ProjectRequestDTO(title = "TCC")
        Mockito.`when`(projectService.add(invalidRequest))
            .thenThrow(InvalidRequestException("título inválido"))
        val failingId = UUID.randomUUID()
        Mockito.`when`(projectService.findById(failingId))
            .thenThrow(RuntimeException("detalhe interno"))
        val client = webClient()

        client.get().uri("/projects/$id").exchange()
            .expectStatus().isNotFound
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project não encontrado: $id")

        client.post().uri("/projects")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"title":"TCC"}""")
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message").isEqualTo("título inválido")

        client.get().uri("/projects/$failingId").exchange()
            .expectStatus().isEqualTo(500)
            .expectBody()
            .jsonPath("$.message").isEqualTo("Internal server error")
    }

    @Test
    fun `http project stage and version routes are mapped`() {
        val projectId = UUID.randomUUID()
        val stageRequest = ProjectStageRequestDTO(projectId, "Etapa", false)
        val stage = stageResponse(progress = 50)
        Mockito.`when`(stageService.add(stageRequest)).thenReturn(stage)

        val bulkRequest = ProjectStageBulkRequestDTO(projectId, listOf("A", "B"))
        val bulk = ProjectStageBulkResponseDTO(arrayListOf(stageResponse(progress = 100)), 100)
        Mockito.`when`(stageService.addMany(bulkRequest)).thenReturn(bulk)

        val version = versionResponse()
        Mockito.`when`(versionService.add(Mockito.any(ProjectVersionRequestDTO::class.java)))
            .thenReturn(version)

        val client = webClient()

        client.post().uri("/project/stage")
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                """{"idProject":"$projectId","title":"Etapa","done":false}"""
            )
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project stage successfully saved")
            .jsonPath("$.data.id").isEqualTo(stage.id.toString())
            .jsonPath("$.links.self").isEqualTo("/project/stage/${stage.id}")

        client.post().uri("/project/stage/bulk")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"idProject":"$projectId","titles":["A","B"]}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project stages successfully saved")
            .jsonPath("$.data.projectProgress").isEqualTo(100)

        val versionRequest = ProjectVersionRequestDTO(projectId, "Versão 1", Date(1_800_000_000_000))
        client.post().uri("/project/version")
            .contentType(MediaType.APPLICATION_JSON)
            .body(versionRequest)
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Project version successfully saved")
            .jsonPath("$.data.id").isEqualTo(version.id.toString())
            .jsonPath("$.links.self").isEqualTo("/project/version/${version.id}")
    }
}
