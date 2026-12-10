package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
		@NotBlank(message = "Enter your first name.")
		@Size(max = 100, message = "First name must be 100 characters or fewer.")
		String firstName,

		@NotBlank(message = "Enter your last name.")
		@Size(max = 100, message = "Last name must be 100 characters or fewer.")
		String lastName,

		@NotBlank(message = "Enter your email address.")
		@Email(message = "Enter a valid email address.")
		@Size(max = 200, message = "Email must be 200 characters or fewer.")
		String email,

		@NotNull(message = "Choose a username.")
		@Pattern(regexp = "[A-Za-z0-9._-]{3,30}", message = "Username must be 3 to 30 letters, numbers, dots, dashes or underscores.")
		String username,

		@NotNull(message = "Choose a password.")
		@Size(min = 8, max = 100, message = "Password must be 8 to 100 characters.")
		String password) {
}
