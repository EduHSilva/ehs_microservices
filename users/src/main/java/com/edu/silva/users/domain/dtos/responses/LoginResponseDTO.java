package com.edu.silva.users.domain.dtos.responses;


import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Date;
import java.util.List;
import java.util.UUID;

public record LoginResponseDTO(
        UUID id,
        String username,
        String email,
        Date lastLogin,
        @Schema(description = "JWT session token (read-only)", accessMode = Schema.AccessMode.READ_ONLY)
        String token,
        List<String> roles,
        List<String> apps) {
}
