package com.example.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
		@NotBlank(message = "Enter your username.")
		@Size(max = 100, message = "Username is too long.")
		String username,

		@NotBlank(message = "Enter your password.")
		@Size(max = 100, message = "Password is too long.")
		String password) {
}
