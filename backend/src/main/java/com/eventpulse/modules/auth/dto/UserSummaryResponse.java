package com.eventpulse.modules.auth.dto;

import com.eventpulse.modules.auth.domain.Role;

import java.util.UUID;

public record UserSummaryResponse(
        UUID id,
        String fullName,
        String email,
        Role role
) {
}
