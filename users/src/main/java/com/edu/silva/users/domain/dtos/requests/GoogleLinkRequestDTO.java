package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record GoogleLinkRequestDTO(
        @NotBlank
        @Schema(description = "Google ID token used to link the account (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String tokenGmail
) {
}
