package com.assetcare.security;

import java.util.UUID;

public record AuthUser(UUID id, String email, UUID sessionId) {}
