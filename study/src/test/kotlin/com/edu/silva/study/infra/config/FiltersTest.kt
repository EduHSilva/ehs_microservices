package com.edu.silva.study.infra.config

import jakarta.servlet.FilterChain
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.time.ZoneId
import java.util.UUID

class FiltersTest {

    private val userFilter = HibernateUserFilter()
    private val timeZoneFilter = TimeZoneFilter()

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun userFilterChain(onCall: () -> Unit = {}): FilterChain =
        FilterChain { _, _ -> onCall() }

    @Test
    fun `user filter sets user context for valid header and clears after chain`() {
        val userId = UUID.randomUUID()
        val request = MockHttpServletRequest("GET", "/projects")
        request.addHeader("X-User-ID", userId.toString())
        val response = MockHttpServletResponse()
        var chainCalls = 0
        var userSeenInChain: UUID? = null

        userFilter.doFilter(
            request,
            response,
            userFilterChain {
                chainCalls++
                userSeenInChain = UserContext.getUser()
            }
        )

        assertThat(chainCalls).isEqualTo(1)
        assertThat(userSeenInChain).isEqualTo(userId)
        assertThat(response.status).isEqualTo(200)
        assertThatThrownBy { UserContext.getUser() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Authenticated user is not available")
    }

    @Test
    fun `user filter overrides previous context with request user`() {
        val previous = UUID.randomUUID()
        val requestUser = UUID.randomUUID()
        UserContext.setUser(previous)
        val request = MockHttpServletRequest("GET", "/notes")
        request.addHeader("X-User-ID", requestUser.toString())
        val response = MockHttpServletResponse()
        var userSeenInChain: UUID? = null

        userFilter.doFilter(request, response, userFilterChain { userSeenInChain = UserContext.getUser() })

        assertThat(userSeenInChain).isEqualTo(requestUser)
        assertThatThrownBy { UserContext.getUser() }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `user filter returns unauthorized when header is missing`() {
        val request = MockHttpServletRequest("GET", "/projects")
        val response = MockHttpServletResponse()
        var chainCalled = false

        userFilter.doFilter(request, response, userFilterChain { chainCalled = true })

        assertThat(chainCalled).isFalse()
        assertThat(response.status).isEqualTo(401)
        assertThat(response.errorMessage).isEqualTo("X-User-ID is required")
        assertThatThrownBy { UserContext.getUser() }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `user filter returns bad request when header is not a valid uuid`() {
        for (value in listOf("not-a-uuid", "", "123")) {
            val request = MockHttpServletRequest("GET", "/projects")
            request.addHeader("X-User-ID", value)
            val response = MockHttpServletResponse()
            var chainCalled = false

            userFilter.doFilter(request, response, userFilterChain { chainCalled = true })

            assertThat(chainCalled).describedAs(value).isFalse()
            assertThat(response.status).describedAs(value).isEqualTo(400)
            assertThat(response.errorMessage).describedAs(value).isEqualTo("Invalid X-User-ID")
        }
    }

    @Test
    fun `user filter clears context when chain throws`() {
        val request = MockHttpServletRequest("GET", "/projects")
        request.addHeader("X-User-ID", UUID.randomUUID().toString())
        val response = MockHttpServletResponse()

        assertThatThrownBy {
            userFilter.doFilter(
                request,
                response,
                FilterChain { _, _ -> throw IllegalStateException("chain failure") }
            )
        }.isInstanceOf(IllegalStateException::class.java).hasMessage("chain failure")

        assertThatThrownBy { UserContext.getUser() }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `user filter skips excluded paths`() {
        val excludedPaths = listOf(
            "/actuator/health",
            "/swagger-ui/index.html",
            "/v3/api-docs/swagger-config",
            "/ping",
            "/internal/study/credits/confirm"
        )

        for (path in excludedPaths) {
            val request = MockHttpServletRequest("GET", path)
            val response = MockHttpServletResponse()
            var chainCalled = false
            var userAvailableInChain = true

            userFilter.doFilter(
                request,
                response,
                userFilterChain {
                    chainCalled = true
                    userAvailableInChain = runCatching { UserContext.getUser() }.isSuccess
                }
            )

            assertThat(chainCalled).describedAs(path).isTrue()
            assertThat(userAvailableInChain).describedAs(path).isFalse()
            assertThat(response.status).describedAs(path).isEqualTo(200)
        }
    }

    @Test
    fun `user filter does not skip regular paths containing excluded prefixes`() {
        val request = MockHttpServletRequest("GET", "/projects/ping")
        val response = MockHttpServletResponse()
        var chainCalled = false

        userFilter.doFilter(request, response, userFilterChain { chainCalled = true })

        assertThat(chainCalled).isFalse()
        assertThat(response.status).isEqualTo(401)
    }

    @Test
    fun `user filter sets admin flag from X-User-Roles and clears it`() {
        val request = MockHttpServletRequest("GET", "/credits")
        request.addHeader("X-User-ID", UUID.randomUUID().toString())
        request.addHeader("X-User-Roles", "USER, admin")
        var adminSeenInChain = false

        userFilter.doFilter(request, MockHttpServletResponse(), userFilterChain {
            adminSeenInChain = UserContext.isAdmin()
        })

        assertThat(adminSeenInChain).isTrue()
        assertThat(UserContext.isAdmin()).isFalse()
    }

    @Test
    fun `user filter keeps non admin user as regular when roles absent or without admin`() {
        for (roles in listOf(null, "USER", "STUDY")) {
            val request = MockHttpServletRequest("GET", "/credits")
            request.addHeader("X-User-ID", UUID.randomUUID().toString())
            if (roles != null) request.addHeader("X-User-Roles", roles)
            var adminSeenInChain = true

            userFilter.doFilter(request, MockHttpServletResponse(), userFilterChain {
                adminSeenInChain = UserContext.isAdmin()
            })

            assertThat(adminSeenInChain).describedAs("roles=$roles").isFalse()
        }
    }

    @Test
    fun `internal token filter rejects missing or wrong token and accepts valid one`() {
        val filter = InternalTokenFilter("segredo")
        val request = MockHttpServletRequest("POST", "/internal/study/credits/confirm")
        val denied = MockHttpServletResponse()
        var chainCalled = false
        filter.doFilter(request, denied, FilterChain { _, _ -> chainCalled = true })
        assertThat(chainCalled).isFalse()
        assertThat(denied.status).isEqualTo(403)
        assertThat(denied.contentAsString).contains("Acesso interno não autorizado")

        val wrong = MockHttpServletRequest("POST", "/internal/study/credits/confirm")
        wrong.addHeader("X-Internal-Token", "outro")
        val wrongResponse = MockHttpServletResponse()
        filter.doFilter(wrong, wrongResponse, FilterChain { _, _ -> chainCalled = true })
        assertThat(chainCalled).isFalse()
        assertThat(wrongResponse.status).isEqualTo(403)

        val valid = MockHttpServletRequest("POST", "/internal/study/credits/confirm")
        valid.addHeader("X-Internal-Token", "segredo")
        val validResponse = MockHttpServletResponse()
        filter.doFilter(valid, validResponse, FilterChain { _, _ -> chainCalled = true })
        assertThat(chainCalled).isTrue()
        assertThat(validResponse.status).isEqualTo(200)

        val public = MockHttpServletRequest("GET", "/credits")
        val publicResponse = MockHttpServletResponse()
        var publicCalled = false
        filter.doFilter(public, publicResponse, FilterChain { _, _ -> publicCalled = true })
        assertThat(publicCalled).isTrue()
    }

    @Test
    fun `internal token filter fails closed when token not configured`() {
        val filter = InternalTokenFilter("")
        val request = MockHttpServletRequest("POST", "/internal/study/credits/confirm")
        request.addHeader("X-Internal-Token", "")
        val response = MockHttpServletResponse()
        var chainCalled = false
        filter.doFilter(request, response, FilterChain { _, _ -> chainCalled = true })
        assertThat(chainCalled).isFalse()
        assertThat(response.status).isEqualTo(403)
    }

    @Test
    fun `time zone filter sets zone during chain and clears after`() {
        val request = MockHttpServletRequest("GET", "/dashboard")
        request.addHeader("X-Time-Zone", "America/Sao_Paulo")
        val response = MockHttpServletResponse()
        var zoneSeenInChain: ZoneId? = null

        timeZoneFilter.doFilter(request, response, FilterChain { _, _ ->
            zoneSeenInChain = RequestTimeZone.get()
        })

        assertThat(zoneSeenInChain).isEqualTo(ZoneId.of("America/Sao_Paulo"))
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault())
        assertThat(response.status).isEqualTo(200)
    }

    @Test
    fun `time zone filter removes previous zone when header is missing`() {
        RequestTimeZone.set("Asia/Tokyo")
        val request = MockHttpServletRequest("GET", "/dashboard")
        val response = MockHttpServletResponse()
        var zoneSeenInChain: ZoneId? = null

        timeZoneFilter.doFilter(request, response, FilterChain { _, _ ->
            zoneSeenInChain = RequestTimeZone.get()
        })

        assertThat(zoneSeenInChain).isEqualTo(ZoneId.systemDefault())
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault())
    }

    @Test
    fun `time zone filter ignores invalid or blank header`() {
        for (header in listOf("Invalid/Zone", "   ", "")) {
            RequestTimeZone.set("Asia/Tokyo")
            val request = MockHttpServletRequest("GET", "/dashboard")
            request.addHeader("X-Time-Zone", header)
            val response = MockHttpServletResponse()
            var zoneSeenInChain: ZoneId? = null

            timeZoneFilter.doFilter(request, response, FilterChain { _, _ ->
                zoneSeenInChain = RequestTimeZone.get()
            })

            assertThat(zoneSeenInChain).describedAs(header).isEqualTo(ZoneId.systemDefault())
            assertThat(RequestTimeZone.get()).describedAs(header).isEqualTo(ZoneId.systemDefault())
        }
    }

    @Test
    fun `time zone filter clears zone when chain throws`() {
        val request = MockHttpServletRequest("GET", "/dashboard")
        request.addHeader("X-Time-Zone", "Europe/Lisbon")
        val response = MockHttpServletResponse()

        assertThatThrownBy {
            timeZoneFilter.doFilter(
                request,
                response,
                FilterChain { _, _ -> throw RuntimeException("boom") }
            )
        }.isInstanceOf(RuntimeException::class.java).hasMessage("boom")

        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault())
    }

    @Test
    fun `time zone filter skips excluded paths without touching zone`() {
        val excludedPaths = listOf(
            "/actuator/info",
            "/swagger-ui/index.html",
            "/v3/api-docs",
            "/ping"
        )

        for (path in excludedPaths) {
            RequestTimeZone.set("Asia/Tokyo")
            val request = MockHttpServletRequest("GET", path)
            val response = MockHttpServletResponse()
            var chainCalled = false
            var zoneSeenInChain: ZoneId? = null

            timeZoneFilter.doFilter(request, response, FilterChain { _, _ ->
                chainCalled = true
                zoneSeenInChain = RequestTimeZone.get()
            })

            assertThat(chainCalled).describedAs(path).isTrue()
            assertThat(zoneSeenInChain).describedAs(path).isEqualTo(ZoneId.of("Asia/Tokyo"))
            assertThat(RequestTimeZone.get()).describedAs(path).isEqualTo(ZoneId.of("Asia/Tokyo"))
        }
    }
}
