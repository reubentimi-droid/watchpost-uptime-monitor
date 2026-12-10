package com.example.demo.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProfileRequest(
		@NotBlank(message = "Enter your first name.")
		@Size(max = 100, message = "First name must be 100 characters or fewer.")
		String firstName,

		@NotBlank(message = "Enter your last name.")
		@Size(max = 100, message = "Last name must be 100 characters or fewer.")
		String lastName,

		@NotBlank(message = "Enter your email address.")
		@Email(message = "Enter a valid email address.")
		@Size(max = 200, message = "Email must be 200 characters or fewer.")
		String email) {
}
