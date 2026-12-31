package com.edu.silva.study.domain

import com.edu.silva.study.domain.dto.requests.FlashcardAudioRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardDeckRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardRequestDTO
import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.requests.FolderRequestDTO
import com.edu.silva.study.domain.dto.requests.NoteRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectRequestDTO
import com.edu.silva.study.domain.dto.requests.ProjectStageBulkRequestDTO
import com.edu.silva.study.domain.dto.requests.ReviewUrlRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.DailyTaskCompletionDTO
import com.edu.silva.study.domain.dto.responses.ProjectResponseDTO
import com.edu.silva.study.domain.dto.responses.ProjectStageResponseDTO
import com.edu.silva.study.domain.dto.responses.ReviewCheckDTO
import com.edu.silva.study.domain.dto.responses.ReviewReferenceDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.domain.dto.responses.TaskResponseDTO
import com.edu.silva.study.domain.entities.Flashcard
import com.edu.silva.study.domain.entities.FlashcardDeck
import com.edu.silva.study.domain.entities.Focus
import com.edu.silva.study.domain.entities.Folder
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.domain.entities.Projects
import com.edu.silva.study.domain.entities.ProjectStage
import com.edu.silva.study.domain.entities.ProjectVersion
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import jakarta.validation.constraints.NotBlank
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.Date
import java.util.UUID
import kotlin.reflect.KClass
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor

class DomainDefaultsAndValidationTest {

    private fun hasNotBlankAnnotation(type: KClass<*>, property: String): Boolean {
        val field = type.java.getDeclaredField(property)
        if (field.isAnnotationPresent(NotBlank::class.java)) return true
        val capitalized = property.replaceFirstChar { it.uppercase() }
        val getter = type.java.declaredMethods.firstOrNull { it.name == "get$capitalized" }
        if (getter != null && getter.isAnnotationPresent(NotBlank::class.java)) return true
        val parameter = type.primaryConstructor?.parameters?.firstOrNull { it.name == property }
        if (parameter != null && parameter.annotations.any { it is NotBlank }) return true
        val propertyAnnotations = type.memberProperties
            .firstOrNull { it.name == property }
            ?.annotations
            ?.any { it is NotBlank } == true
        return propertyAnnotations
    }

    @Test
    fun `project entity has expected defaults`() {
        val project = Projects()

        assertThat(project.id).isNull()
        assertThat(project.title).isEmpty()
        assertThat(project.status).isEqualTo(ProjectStatus.WAITING)
        assertThat(project.advisor).isNull()
        assertThat(project.link).isNull()
        assertThat(project.userId).isNull()
        assertThat(project.versions).isEmpty()
        assertThat(project.stages).isEmpty()
        assertThat(project.createdDate).isNull()
        assertThat(project.updatedDate).isNull()
    }

    @Test
    fun `project collections are mutable`() {
        val project = Projects()
        val stage = ProjectStage(project = project, name = "Etapa")
        val version = ProjectVersion(project = project, title = "Versão")

        project.stages.add(stage)
        project.versions.add(version)

        assertThat(project.stages).containsExactly(stage)
        assertThat(project.versions).containsExactly(version)
    }

    @Test
    fun `project stage and version entities have expected defaults`() {
        val stage = ProjectStage()
        assertThat(stage.id).isNull()
        assertThat(stage.project).isNull()
        assertThat(stage.name).isEmpty()
        assertThat(stage.done).isFalse()
        assertThat(stage.userId).isNull()
        assertThat(stage.createdDate).isNull()
        assertThat(stage.updatedDate).isNull()

        val version = ProjectVersion()
        assertThat(version.id).isNull()
        assertThat(version.project).isNull()
        assertThat(version.title).isEmpty()
        assertThat(version.userId).isNull()
        assertThat(version.dueDate).isNull()
        assertThat(version.createdDate).isNull()
        assertThat(version.updatedDate).isNull()
    }

    @Test
    fun `notes and folder entities have expected defaults`() {
        val note = Notes()
        assertThat(note.id).isNull()
        assertThat(note.title).isEmpty()
        assertThat(note.content).isEmpty()
        assertThat(note.userId).isNull()
        assertThat(note.folder).isNull()
        assertThat(note.createdDate).isNull()
        assertThat(note.updatedDate).isNull()

        val folder = Folder()
        assertThat(folder.id).isNull()
        assertThat(folder.name).isEmpty()
        assertThat(folder.userId).isNull()
        assertThat(folder.notes).isEmpty()
        assertThat(folder.parent).isNull()
        assertThat(folder.subfolders).isEmpty()
        assertThat(folder.createdDate).isNull()
        assertThat(folder.updatedDate).isNull()

        val anotherFolder = Folder(name = "Pasta")
        folder.notes.add(Notes(title = "Nota", folder = anotherFolder))
        assertThat(folder.notes).hasSize(1)
    }

    @Test
    fun `focus entity has expected defaults`() {
        val focus = Focus()

        assertThat(focus.id).isNull()
        assertThat(focus.minutes).isEqualTo(0)
        assertThat(focus.title).isEmpty()
        assertThat(focus.userId).isNull()
        assertThat(focus.completedAt).isNull()
        assertThat(focus.createdDate).isNull()
        assertThat(focus.updatedDate).isNull()
    }

    @Test
    fun `flashcard entities have expected defaults`() {
        val before = System.currentTimeMillis()
        val card = Flashcard()
        val after = System.currentTimeMillis()

        assertThat(card.id).isNull()
        assertThat(card.deck).isNull()
        assertThat(card.front).isEmpty()
        assertThat(card.back).isEmpty()
        assertThat(card.userId).isNull()
        assertThat(card.dueDate).isNotNull()
        assertThat(card.dueDate.time).isBetween(before - 1000, after + 1000)
        assertThat(card.intervalDays).isEqualTo(0)
        assertThat(card.easeFactor).isEqualTo(2.5)
        assertThat(card.repetitions).isEqualTo(0)
        assertThat(card.lastReviewedAt).isNull()
        assertThat(card.createdDate).isNull()
        assertThat(card.updatedDate).isNull()

        val deck = FlashcardDeck()
        assertThat(deck.id).isNull()
        assertThat(deck.name).isEmpty()
        assertThat(deck.description).isNull()
        assertThat(deck.userId).isNull()
        assertThat(deck.cards).isEmpty()
        assertThat(deck.createdDate).isNull()
        assertThat(deck.updatedDate).isNull()
        deck.cards.add(card)
        assertThat(deck.cards).containsExactly(card)
    }

    @Test
    fun `project status exposes expected workflow order`() {
        assertThat(ProjectStatus.values().toList())
            .containsExactly(ProjectStatus.WAITING, ProjectStatus.WORKING, ProjectStatus.DONE)
        assertThat(ProjectStatus.valueOf("WORKING")).isEqualTo(ProjectStatus.WORKING)
    }

    @Test
    fun `request DTOs have expected defaults`() {
        val project = ProjectRequestDTO(title = "Projeto")
        assertThat(project.id).isNull()
        assertThat(project.title).isEqualTo("Projeto")
        assertThat(project.status).isNull()
        assertThat(project.advisor).isNull()
        assertThat(project.link).isNull()

        val note = NoteRequestDTO(title = "T", content = "C")
        assertThat(note.folderId).isNull()

        val bulk = ProjectStageBulkRequestDTO(UUID.randomUUID())
        assertThat(bulk.titles).isEmpty()

        val deck = FlashcardDeckRequestDTO("Baralho")
        assertThat(deck.description).isNull()

        val card = FlashcardRequestDTO("Frente", "Verso")
        assertThat(card.dueDate).isNull()
        assertThat(card.audio).isNull()

        val cardWithAudio = FlashcardRequestDTO(
            "Frente",
            "Verso",
            audio = FlashcardAudioRequestDTO("GOOGLE_DRIVE", "file-1", "aula.mp3", "audio/mpeg", 1024)
        )
        assertThat(cardWithAudio.audio).isNotNull

        val simulation = SimulationGenerateRequestDTO()
        assertThat(simulation.folderIds).isNull()
        assertThat(simulation.noteIds).isNull()
        assertThat(simulation.questionCount).isEqualTo(5)
        assertThat(simulation.difficulty).isEqualTo("medium")
    }

    @Test
    fun `response DTOs have expected defaults`() {
        val stage = ProjectStageResponseDTO(UUID.randomUUID(), "Etapa", done = false)
        assertThat(stage.projectProgress).isNull()

        val project = ProjectResponseDTO(
            id = UUID.randomUUID(),
            title = "Projeto",
            versions = arrayListOf(),
            stages = arrayListOf(),
            status = ProjectStatus.WORKING,
            progress = 10,
            advisor = "Orientador"
        )
        assertThat(project.link).isEmpty()

        val check = ReviewCheckDTO("Título", passed = true)
        assertThat(check.hint).isNull()

        val reference = ReviewReferenceDTO("SILVA, 2023", "Válida")
        assertThat(reference.hint).isNull()

        val report = ReviewReportResponseDTO(
            documentTitle = "Documento",
            wordCount = 10,
            characterCount = 50,
            excerpt = "Trecho",
            abntChecks = emptyList(),
            references = emptyList(),
            suggestions = emptyList()
        )
        assertThat(report.fileName).isNull()

        val task = TaskResponseDTO()
        assertThat(task.id).isNull()
        assertThat(task.createdDate).isNull()
        assertThat(task.title).isNull()
        assertThat(task.startDate).isNull()
        assertThat(task.endDate).isNull()
        assertThat(task.type).isNull()
        assertThat(task.status).isNull()
        assertThat(task.projectId).isNull()
        assertThat(task.dailyCompletions).isNull()

        val completion = DailyTaskCompletionDTO(null)
        assertThat(completion.completionDate).isNull()
    }

    @Test
    fun `request DTOs declare NotBlank on required fields`() {
        assertThat(hasNotBlankAnnotation(FlashcardDeckRequestDTO::class, "name")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardRequestDTO::class, "front")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardRequestDTO::class, "back")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardReviewRequestDTO::class, "quality")).isTrue()
        assertThat(hasNotBlankAnnotation(FolderRequestDTO::class, "name")).isTrue()
        assertThat(hasNotBlankAnnotation(ReviewUrlRequestDTO::class, "url")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardAudioRequestDTO::class, "provider")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardAudioRequestDTO::class, "fileId")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardAudioRequestDTO::class, "name")).isTrue()
        assertThat(hasNotBlankAnnotation(FlashcardAudioRequestDTO::class, "mimeType")).isTrue()
    }

    @Test
    fun `optional request DTO fields do not declare NotBlank`() {
        assertThat(hasNotBlankAnnotation(FlashcardDeckRequestDTO::class, "description")).isFalse()
        assertThat(hasNotBlankAnnotation(FlashcardRequestDTO::class, "dueDate")).isFalse()
        assertThat(hasNotBlankAnnotation(FlashcardRequestDTO::class, "audio")).isFalse()
        assertThat(hasNotBlankAnnotation(FlashcardAudioRequestDTO::class, "sizeBytes")).isFalse()
    }

    @Test
    fun `custom exceptions format messages and extend RuntimeException`() {
        val notFound = EntityNotFoundException("Projeto", 42)
        assertThat(notFound)
            .isInstanceOf(RuntimeException::class.java)
            .hasMessage("Projeto não encontrado: 42")

        val notFoundWithoutId = EntityNotFoundException("Nota", null)
        assertThat(notFoundWithoutId.message).isEqualTo("Nota não encontrado: null")

        val invalid = InvalidRequestException("Requisição inválida")
        assertThat(invalid)
            .isInstanceOf(RuntimeException::class.java)
            .hasMessage("Requisição inválida")
    }
}
