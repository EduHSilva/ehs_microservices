package com.edu.silva.study.infra.config

import java.util.UUID

object UserContext {
    private val currentUser = ThreadLocal<UUID>()
    private val adminFlag = ThreadLocal<Boolean>()

    fun setUser(userId: UUID, admin: Boolean = false) {
        currentUser.set(userId)
        adminFlag.set(admin)
    }

    fun getUser(): UUID = currentUser.get()
        ?: throw IllegalStateException("Authenticated user is not available")

    fun isAdmin(): Boolean = adminFlag.get() == true

    fun clear() {
        currentUser.remove()
        adminFlag.remove()
    }
}
