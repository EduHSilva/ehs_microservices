package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.SimulationAttempt
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface SimulationAttemptRepository : JpaRepository<SimulationAttempt, UUID> {
    fun findAllBySimulationIdAndUserIdOrderBySubmittedAtDesc(simulationId: UUID, userId: UUID): List<SimulationAttempt>
    fun findAllBySimulationIdInAndUserId(simulationIds: Collection<UUID>, userId: UUID): List<SimulationAttempt>
    fun findTopBySimulationIdAndUserIdOrderBySubmittedAtDesc(simulationId: UUID, userId: UUID): Optional<SimulationAttempt>
}
