package com.edu.silva.study.infra.tasks

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

class TasksClientTest {

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String?>
    )

    private var server: HttpServer? = null
    private var baseUrl: String = ""
    private val requests = CopyOnWriteArrayList<CapturedRequest>()

    private val user = UUID.randomUUID()
    private val start = LocalDate.of(2026, 1, 1)
    private val end = LocalDate.of(2026, 12, 31)
    private val zone = ZoneId.of("America/Sao_Paulo")

    @AfterEach
    fun tearDown() {
        server?.stop(0)
        server = null
        requests.clear()
    }

    private fun startServer(responder: (HttpExchange) -> Unit) {
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        httpServer.createContext("/") { exchange ->
            try {
                val uri = exchange.requestURI
                requests.add(
                    CapturedRequest(
                        method = exchange.requestMethod,
                        path = uri.path,
                        query = parseQuery(uri.rawQuery),
                        headers = exchange.requestHeaders.entries.associate { entry ->
                            entry.key.lowercase() to entry.value.firstOrNull()
                        }
                    )
                )
                responder(exchange)
            } finally {
                exchange.close()
            }
        }
        httpServer.start()
        server = httpServer
        baseUrl = "http://127.0.0.1:${httpServer.address.port}"
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        return query.split("&")
            .filter { it.isNotBlank() }
            .associate { part ->
                val index = part.indexOf('=')
                val key = if (index >= 0) part.substring(0, index) else part
                val value = if (index >= 0) part.substring(index + 1) else ""
                URLDecoder.decode(key, StandardCharsets.UTF_8) to
                    URLDecoder.decode(value, StandardCharsets.UTF_8)
            }
    }

    private fun respondJson(exchange: HttpExchange, body: String, status: Int = 200) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        if (bytes.isEmpty()) {
            exchange.sendResponseHeaders(status, -1)
        } else {
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun taskJson(index: Int): String =
        """{"id":"${UUID.randomUUID()}","title":"Task $index","type":"UNIQUE","status":"PENDING"}"""

    private fun pageJson(total: Long, page: Int, items: List<String>): String =
        """{"message":"Find all data successfully","data":{"total":$total,"page":$page,"size":200,"items":[${items.joinToString(",")}]}}"""

    private fun queryParam(exchange: HttpExchange, name: String): String? =
        parseQuery(exchange.requestURI.rawQuery)[name]

    @Test
    fun `tasksForUser returns single page and sends user timezone and pagination parameters`() {
        val expectedId = UUID.randomUUID()
        val body = """{"message":"ok","data":{"total":1,"page":0,"size":200,"items":[{"id":"$expectedId","title":"Task 1","type":"UNIQUE","status":"PENDING"}]}}"""
        startServer { exchange -> respondJson(exchange, body) }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).hasSize(1)
        assertThat(result[0].id).isEqualTo(expectedId)
        assertThat(result[0].title).isEqualTo("Task 1")
        assertThat(result[0].type).isEqualTo("UNIQUE")
        assertThat(result[0].status).isEqualTo("PENDING")

        assertThat(requests).hasSize(1)
        val request = requests[0]
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.path).isEqualTo("/")
        assertThat(request.query)
            .containsEntry("page", "0")
            .containsEntry("size", "200")
            .containsEntry("start", "2026-01-01")
            .containsEntry("end", "2026-12-31")
            .doesNotContainKey("projectId")
        assertThat(request.headers["x-user-id"]).isEqualTo(user.toString())
        assertThat(request.headers["x-time-zone"]).isEqualTo("America/Sao_Paulo")
    }

    @Test
    fun `tasksForUser sends project id filter when provided`() {
        val projectId = UUID.randomUUID()
        startServer { exchange ->
            respondJson(exchange, pageJson(1, 0, listOf(taskJson(1))))
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone, projectId)

        assertThat(result).hasSize(1)
        assertThat(requests).hasSize(1)
        assertThat(requests[0].query)
            .containsEntry("projectId", projectId.toString())
            .containsEntry("start", "2026-01-01")
            .containsEntry("end", "2026-12-31")
    }

    @Test
    fun `tasksForUser paginates until collected size reaches total`() {
        startServer { exchange ->
            when (queryParam(exchange, "page")) {
                "0" -> respondJson(exchange, pageJson(4, 0, listOf(taskJson(1), taskJson(2))))
                "1" -> respondJson(exchange, pageJson(4, 1, listOf(taskJson(3), taskJson(4))))
                else -> respondJson(exchange, pageJson(4, 2, emptyList()))
            }
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result.map { it.title }).containsExactly("Task 1", "Task 2", "Task 3", "Task 4")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { it.query["page"] }).containsExactly("0", "1")
        assertThat(requests.map { it.query["size"] }).containsOnly("200")
    }

    @Test
    fun `tasksForUser stops when server returns empty items even with remaining total`() {
        startServer { exchange ->
            respondJson(exchange, pageJson(10, 0, emptyList()))
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).isEmpty()
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `tasksForUser stops when total is zero and page is empty`() {
        startServer { exchange ->
            respondJson(exchange, pageJson(0, 0, emptyList()))
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).isEmpty()
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `tasksForUser returns empty list when tasks service responds with error`() {
        startServer { exchange ->
            respondJson(exchange, """{"message":"erro interno"}""", 500)
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).isEmpty()
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `tasksForUser returns partial items when a later page fails`() {
        startServer { exchange ->
            when (queryParam(exchange, "page")) {
                "0" -> respondJson(exchange, pageJson(4, 0, listOf(taskJson(1), taskJson(2))))
                else -> respondJson(exchange, """{"message":"erro"}""", 503)
            }
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result.map { it.title }).containsExactly("Task 1", "Task 2")
        assertThat(requests).hasSize(2)
        assertThat(requests.map { it.query["page"] }).containsExactly("0", "1")
    }

    @Test
    fun `tasksForUser returns empty list when response body has no data`() {
        startServer { exchange ->
            respondJson(exchange, """{"message":"ok","data":null}""")
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).isEmpty()
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `tasksForUser returns empty list when server returns empty body`() {
        startServer { exchange ->
            respondJson(exchange, "", 200)
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).isEmpty()
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `tasksForUser truncates pagination at twenty five pages`() {
        startServer { exchange ->
            val page = queryParam(exchange, "page")?.toInt() ?: 0
            respondJson(exchange, pageJson(1_000_000, page, listOf(taskJson(page + 1))))
        }
        val client = TasksClient(baseUrl)

        val result = client.tasksForUser(user, start, end, zone)

        assertThat(result).hasSize(25)
        assertThat(requests).hasSize(25)
        assertThat(requests.map { it.query["page"] })
            .containsExactlyElementsOf((0..24).map { it.toString() })
        assertThat(result.first().title).isEqualTo("Task 1")
        assertThat(result.last().title).isEqualTo("Task 25")
    }
}
