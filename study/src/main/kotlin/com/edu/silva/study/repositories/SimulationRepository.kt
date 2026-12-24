package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.Simulation
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.Optional
import java.util.UUID

interface SimulationRepository : JpaRepository<Simulation, UUID> {
    fun findByIdAndUserId(id: UUID, userId: UUID): Optional<Simulation>
    fun findAllByUserId(userId: UUID, pageable: Pageable): Page<Simulation>
}
