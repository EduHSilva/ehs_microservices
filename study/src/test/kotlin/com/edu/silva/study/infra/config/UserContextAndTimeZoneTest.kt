package com.edu.silva.study.infra.config

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class UserContextAndTimeZoneTest {

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    @Test
    fun `user context throws when no user is available`() {
        UserContext.clear()

        assertThatThrownBy { UserContext.getUser() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Authenticated user is not available")
    }

    @Test
    fun `user context stores retrieves replaces and clears user`() {
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()

        UserContext.setUser(first)
        assertThat(UserContext.getUser()).isEqualTo(first)

        UserContext.setUser(second)
        assertThat(UserContext.getUser()).isEqualTo(second)

        UserContext.clear()
        assertThatThrownBy { UserContext.getUser() }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Authenticated user is not available")
    }

    @Test
    fun `user context is isolated per thread`() {
        val mainUser = UUID.randomUUID()
        val otherUser = UUID.randomUUID()
        UserContext.setUser(mainUser)

        var errorInThread: Throwable? = null
        var userInThread: UUID? = null
        val thread = Thread {
            try {
                UserContext.getUser()
            } catch (ex: IllegalStateException) {
                errorInThread = ex
            }
            UserContext.setUser(otherUser)
            userInThread = UserContext.getUser()
            UserContext.clear()
        }
        thread.start()
        thread.join()

        assertThat(errorInThread)
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Authenticated user is not available")
        assertThat(userInThread).isEqualTo(otherUser)
        assertThat(UserContext.getUser()).isEqualTo(mainUser)
    }

    @Test
    fun `request time zone defaults to system default`() {
        RequestTimeZone.clear()

        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault())
        assertThat(RequestTimeZone.today()).isEqualTo(LocalDate.now(ZoneId.systemDefault()))
    }

    @Test
    fun `request time zone accepts region and offset ids`() {
        RequestTimeZone.set("America/Sao_Paulo")
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of("America/Sao_Paulo"))
        assertThat(RequestTimeZone.today()).isEqualTo(LocalDate.now(ZoneId.of("America/Sao_Paulo")))

        RequestTimeZone.set("UTC")
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of("UTC"))

        RequestTimeZone.set("+02:00")
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of("+02:00"))
    }

    @Test
    fun `request time zone removes value on null blank or invalid input`() {
        val default = ZoneId.systemDefault()

        RequestTimeZone.set("Asia/Tokyo")
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of("Asia/Tokyo"))

        RequestTimeZone.set(null)
        assertThat(RequestTimeZone.get()).isEqualTo(default)

        RequestTimeZone.set("Asia/Tokyo")
        RequestTimeZone.set("   ")
        assertThat(RequestTimeZone.get()).isEqualTo(default)

        RequestTimeZone.set("Asia/Tokyo")
        RequestTimeZone.set("")
        assertThat(RequestTimeZone.get()).isEqualTo(default)

        RequestTimeZone.set("Asia/Tokyo")
        RequestTimeZone.set("Zona/Invalida")
        assertThat(RequestTimeZone.get()).isEqualTo(default)
    }

    @Test
    fun `request time zone clear restores system default`() {
        RequestTimeZone.set("Europe/Lisbon")
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of("Europe/Lisbon"))

        RequestTimeZone.clear()
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault())
    }

    @Test
    fun `request time zone is isolated per thread`() {
        val zoneId = if (ZoneId.systemDefault() == ZoneId.of("Pacific/Kiritimati")) {
            "America/Sao_Paulo"
        } else {
            "Pacific/Kiritimati"
        }
        RequestTimeZone.set(zoneId)

        var zoneInThread: ZoneId? = null
        val thread = Thread {
            zoneInThread = RequestTimeZone.get()
            RequestTimeZone.set("Asia/Tokyo")
            RequestTimeZone.clear()
        }
        thread.start()
        thread.join()

        assertThat(zoneInThread).isEqualTo(ZoneId.systemDefault())
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.of(zoneId))
    }
}
