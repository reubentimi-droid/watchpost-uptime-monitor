package com.example.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Add or edit a monitor. Target is a URL for HTTP, host:port for TCP, and unused for HEARTBEAT.
 */
public record MonitorRequest(
		@NotBlank(message = "Give the device a name.")
		@Size(max = 80, message = "Name must be 80 characters or fewer.")
		String name,

		@NotNull(message = "Choose how to check the device.")
		@Pattern(regexp = "HTTP|TCP|HEARTBEAT", message = "Check type must be HTTP, TCP or HEARTBEAT.")
		String type,

		@Size(max = 300, message = "Address must be 300 characters or fewer.")
		String target,

		@NotNull(message = "Choose how often to check.")
		@Min(value = 1, message = "The shortest interval is 1 minute.")
		@Max(value = 1440, message = "The longest interval is 24 hours.")
		Long intervalMinutes) {
}
