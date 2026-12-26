package com.krikbuzz.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    public record SignupRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Please enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 6, max = 100, message = "Password must be at least 6 characters")
            String password,

            @NotBlank(message = "Name is required")
            @Size(min = 1, max = 80, message = "Name must be between 1 and 80 characters")
            String name
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Please enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {}

    public record UserInfo(
            Long id,
            String email,
            String name,
            String role
    ) {}

    public record AuthResponse(
            String token,
            UserInfo user
    ) {}
}
