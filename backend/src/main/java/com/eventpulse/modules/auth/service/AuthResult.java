package com.eventpulse.modules.auth.service;

import com.eventpulse.modules.auth.dto.AuthResponse;

public record AuthResult(
        AuthResponse response,
        String rawRefreshToken
) {
}
