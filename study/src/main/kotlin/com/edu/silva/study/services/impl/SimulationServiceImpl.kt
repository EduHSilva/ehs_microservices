package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.SimulationAttemptRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.SimulationAttemptResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationDetailResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationQuestionDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationSummaryResponseDTO
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.domain.entities.Simulation
import com.edu.silva.study.domain.entities.SimulationAttempt
import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.infra.ai.GroqQuizClient
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.FolderRepository
import com.edu.silva.study.repositories.NotesRepository
import com.edu.silva.study.repositories.SimulationAttemptRepository
import com.edu.silva.study.repositories.SimulationRepository
import com.edu.silva.study.services.SimulationService
import com.edu.silva.study.services.StudyCreditsService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

@Service
class SimulationServiceImpl(
    private val notesRepository: NotesRepository,
    private val folderRepository: FolderRepository,
    private val simulationRepository: SimulationRepository,
    private val attemptRepository: SimulationAttemptRepository,
    private val groq: GroqQuizClient,
    private val mapper: ObjectMapper,
    private val creditsService: StudyCreditsService
) : SimulationService {

    override fun generate(request: SimulationGenerateRequestDTO): SimulationResponseDTO {
        val userId = UserContext.getUser()
        return creditsService.withCredit(StudyCreditFeature.SIMULATION) {
            generateInternal(userId, request)
        }
    }

    private fun generateInternal(userId: UUID, request: SimulationGenerateRequestDTO): SimulationResponseDTO {
        val notes = resolveNotes(userId, request)
        if (notes.isEmpty()) {
            throw InvalidRequestException("Select at least one note or folder with notes")
        }

        val questionCount = min(20, max(1, request.questionCount ?: 5))
        val difficulty = normalizeDifficulty(request.difficulty)
        val context = buildContext(notes)
        val prompt = buildPrompt(context, questionCount, difficulty)
        val raw = groq.generate(prompt)
        val parsed = parseResponse(raw, questionCount)
        val simulation = Simulation(
            userId = userId,
            title = parsed.title,
            difficulty = difficulty,
            questionCount = parsed.questions.size,
            questionsJson = mapper.writeValueAsString(parsed.questions)
        )
        val saved = simulationRepository.saveAndFlush(simulation)
        return SimulationResponseDTO(
            id = saved.id,
            title = saved.title,
            questions = parsed.questions,
            difficulty = saved.difficulty,
            createdAt = saved.createdDate
        )
    }

    @Transactional(readOnly = true)
    override fun findAll(page: Int, size: Int): Page<SimulationSummaryResponseDTO> {
        val userId = UserContext.getUser()
        val safePage = page.coerceAtLeast(0)
        val safeSize = size.coerceIn(1, 100)
        val pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdDate"))
        val simulations = simulationRepository.findAllByUserId(userId, pageable)
        val ids = simulations.content.mapNotNull { it.id }
        val attempts = if (ids.isEmpty()) {
            emptyList()
        } else {
            attemptRepository.findAllBySimulationIdInAndUserId(ids, userId)
        }
        val attemptsBySimulation = attempts.groupBy { it.simulation?.id }
        return simulations.map { simulation ->
            val list = attemptsBySimulation[simulation.id].orEmpty()
            val last = list.maxByOrNull { it.submittedAt }
            SimulationSummaryResponseDTO(
                id = simulation.id!!,
                title = simulation.title,
                difficulty = simulation.difficulty,
                questionCount = simulation.questionCount,
                createdAt = simulation.createdDate,
                attemptsCount = list.size.toLong(),
                bestCorrect = list.maxOfOrNull { it.correct },
                lastCorrect = last?.correct,
                lastAttemptAt = last?.submittedAt
            )
        }
    }

    @Transactional(readOnly = true)
    override fun findById(id: UUID?): SimulationDetailResponseDTO {
        val userId = UserContext.getUser()
        val simulation = findSimulationEntity(id, userId)
        val attempts = attemptRepository
            .findAllBySimulationIdAndUserIdOrderBySubmittedAtDesc(simulation.id!!, userId)
            .map { it.toResponse(simulation.id!!) }
        return SimulationDetailResponseDTO(
            id = simulation.id!!,
            title = simulation.title,
            difficulty = simulation.difficulty,
            questionCount = simulation.questionCount,
            createdAt = simulation.createdDate,
            questions = readQuestions(simulation.questionsJson),
            attempts = attempts
        )
    }

    @Transactional
    override fun submitAttempt(
        id: UUID?,
        request: SimulationAttemptRequestDTO?
    ): SimulationAttemptResponseDTO {
        val userId = UserContext.getUser()
        val simulation = findSimulationEntity(id, userId)
        val questions = readQuestions(simulation.questionsJson)
        val requestedAnswers = request?.answers ?: emptyList()
        if (requestedAnswers.size > questions.size) {
            throw InvalidRequestException("Answers count exceeds questions count")
        }
        requestedAnswers.forEachIndexed { index, answer ->
            if (answer != null && (answer < 0 || answer >= questions[index].options.size)) {
                throw InvalidRequestException("Invalid answer index")
            }
        }
        val answers = List(questions.size) { index -> requestedAnswers.getOrNull(index) }
        val correct = questions.indices.count { index -> answers[index] == questions[index].correctIndex }
        val attempt = SimulationAttempt(
            simulation = simulation,
            userId = userId,
            correct = correct,
            total = questions.size,
            answersJson = mapper.writeValueAsString(answers),
            submittedAt = java.util.Date()
        )
        val saved = attemptRepository.saveAndFlush(attempt)
        return saved.toResponse(simulation.id!!)
    }

    @Transactional
    override fun delete(id: UUID?) {
        val userId = UserContext.getUser()
        val simulation = findSimulationEntity(id, userId)
        simulationRepository.delete(simulation)
    }

    private fun findSimulationEntity(id: UUID?, userId: UUID): Simulation {
        if (id == null) throw EntityNotFoundException("Simulation", id)
        return simulationRepository.findByIdAndUserId(id, userId)
            .orElseThrow { EntityNotFoundException("Simulation", id) }
    }

    private fun readQuestions(json: String): List<SimulationQuestionDTO> {
        val node = runCatching { mapper.readTree(json) }.getOrNull()
        if (node == null || !node.isArray) return emptyList()
        return node.mapNotNull { parseQuestion(it) }
    }

    private fun readAnswers(json: String): List<Int?> {
        val node = runCatching { mapper.readTree(json) }.getOrNull()
        if (node == null || !node.isArray) return emptyList()
        return node.map { if (it.isNull) null else it.asInt() }
    }

    private fun SimulationAttempt.toResponse(simulationId: UUID): SimulationAttemptResponseDTO =
        SimulationAttemptResponseDTO(
            id = id!!,
            simulationId = simulationId,
            correct = correct,
            total = total,
            answers = readAnswers(answersJson),
            submittedAt = submittedAt
        )

    private fun resolveNotes(userId: UUID, request: SimulationGenerateRequestDTO): List<Notes> {
        val noteIds = request.noteIds?.filterNotNull()?.toSet().orEmpty()
        val folderIds = request.folderIds?.filterNotNull()?.toSet().orEmpty()
        val subfolderIds = if (folderIds.isNotEmpty()) {
            folderRepository.findAllByUserIdAndParentIdIn(userId, folderIds).mapNotNull { it.id }.toSet()
        } else {
            emptySet()
        }
        val byId = if (noteIds.isNotEmpty()) notesRepository.findAllByUserIdAndIdIn(userId, noteIds) else emptyList()
        val byFolder = if (folderIds.isNotEmpty()) {
            notesRepository.findAllByUserIdAndFolderIdIn(userId, folderIds + subfolderIds)
        } else {
            emptyList()
        }
        val merged = LinkedHashMap<UUID, Notes>()
        (byId + byFolder).forEach { note -> note.id?.let { merged[it] = note } }
        return merged.values.toList()
    }

    private fun normalizeDifficulty(value: String?): String {
        return when (value?.trim()?.lowercase()) {
            "easy", "facil", "fácil" -> "easy"
            "hard", "dificil", "difícil" -> "hard"
            else -> "medium"
        }
    }

    private fun buildContext(notes: List<Notes>): String {
        val maxTotal = 12000
        val sb = StringBuilder()
        for (note in notes) {
            val title = note.title.ifBlank { "Sem título" }
            val content = note.content.trim()
            if (content.isBlank()) continue
            val block = "### Nota: $title\n$content\n\n"
            if (sb.length + block.length > maxTotal) {
                val remaining = maxTotal - sb.length
                if (remaining > 200) sb.append(block.take(remaining)).append("\n[...]\n")
                break
            }
            sb.append(block)
        }
        val result = sb.toString().trim()
        if (result.isBlank()) throw InvalidRequestException("The selected notes have no content")
        return result
    }

    private fun buildPrompt(context: String, questionCount: Int, difficulty: String): String {
        return """
Gere um simulado de estudo com base SOMENTE no conteúdo abaixo.

Regras:
- Idioma: o mesmo idioma do conteúdo.
- Quantidade: exatamente $questionCount perguntas.
- Dificuldade: $difficulty.
- Cada pergunta deve ter 4 alternativas.
- "correctIndex" é o índice (0-3) da alternativa correta.
- Inclua uma explicação curta e objetiva.
- "sourceNoteTitle" deve indicar de qual nota veio (quando possível).
- Responda APENAS com JSON válido neste formato:
{
  "title": "titulo curto do simulado",
  "questions": [
    {
      "prompt": "...",
      "options": ["A", "B", "C", "D"],
      "correctIndex": 0,
      "explanation": "...",
      "sourceNoteTitle": "..."
    }
  ]
}

CONTEÚDO:
$context
""".trim()
    }

    private fun parseResponse(raw: String, expected: Int): SimulationResponseDTO {
        val json = extractJson(raw)
        val node = runCatching { mapper.readTree(json) }.getOrElse {
            throw InvalidRequestException("AI returned an invalid quiz format")
        }
        val title = node.path("title").asText("Simulado")
        val questionsNode = node.path("questions")
        if (!questionsNode.isArray || questionsNode.isEmpty) {
            throw InvalidRequestException("AI returned an invalid quiz format")
        }
        val questions = mutableListOf<SimulationQuestionDTO>()
        for (q in questionsNode) {
            val parsed = parseQuestion(q) ?: continue
            questions.add(parsed)
            if (questions.size >= expected) break
        }
        if (questions.isEmpty()) throw InvalidRequestException("AI returned an invalid quiz format")
        return SimulationResponseDTO(
            title = title.ifBlank { "Simulado" },
            questions = questions,
            difficulty = null,
            createdAt = null
        )
    }

    private fun parseQuestion(q: JsonNode): SimulationQuestionDTO? {
        val prompt = q.path("prompt").asText("").trim()
        val optionsNode = q.path("options")
        if (prompt.isBlank() || !optionsNode.isArray) return null
        val originalOptions = optionsNode.map { it.asText("") }
        val configuredCorrect = q.path("correctIndex").asInt(-1)
        val options = mutableListOf<String>()
        var correct = -1
        originalOptions.forEachIndexed { index, option ->
            if (option.isNotBlank()) {
                if (index == configuredCorrect) correct = options.size
                options.add(option)
            }
        }
        if (options.size < 2 || correct !in options.indices) return null
        val explanation = q.path("explanation").asText("").trim().ifBlank { null }
        val source = q.path("sourceNoteTitle").asText("").trim().ifBlank { null }
        return SimulationQuestionDTO(
            prompt = prompt,
            options = options,
            correctIndex = correct,
            explanation = explanation,
            sourceNoteTitle = source
        )
    }

    private fun extractJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```")
        val match = fence.find(trimmed)
        if (match != null) return match.groupValues[1].trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start >= 0 && end > start) return trimmed.substring(start, end + 1)
        return trimmed
    }
}
