package com.edu.silva.budgets.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.budgets.domain.dtos.responses.DashboardKanbanResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardResponseDTO;
import com.edu.silva.budgets.services.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Dashboard", description = "Overview metrics and kanban pipeline for the authenticated user")
@RestController
public class DashboardController {
    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @Operation(
            summary = "Get dashboard overview",
            description = "Returns client and service counters and the most recent budgets for the authenticated user."
    )
    @GetMapping("/dashboard")
    public ResponseEntity<DefaultResponse<DashboardResponseDTO>> getData() {
        DashboardResponseDTO dto = service.getData();
        return ResponseEntity.ok(
                new DefaultResponse<>("Find data successfully", dto)
        );
    }

    @Operation(
            summary = "Get kanban pipeline",
            description = "Returns the news, working and done columns ordered by kanban position for the authenticated user."
    )
    @GetMapping("/dashboard/kanban")
    public ResponseEntity<DefaultResponse<DashboardKanbanResponseDTO>> getDataKanban() {
        DashboardKanbanResponseDTO dto = service.getDataKanban();
        return ResponseEntity.ok(
                new DefaultResponse<>("Find data successfully", dto)
        );
    }
}
