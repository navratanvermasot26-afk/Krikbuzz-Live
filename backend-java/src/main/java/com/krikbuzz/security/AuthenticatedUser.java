package com.krikbuzz.security;

public record AuthenticatedUser(
        Long id,
        String email,
        String name,
        String role
) {}
