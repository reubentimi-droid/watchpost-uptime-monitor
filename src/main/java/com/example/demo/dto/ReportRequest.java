package com.example.demo.dto;

import jakarta.validation.constraints.Size;

/**
 * Structured request for an AI health report. Both fields are optional.
 */
public record ReportRequest(
		@Size(max = 100, message = "Audience must be 100 characters or fewer.") String audience,
		@Size(max = 300, message = "Focus must be 300 characters or fewer.") String focus) {
}
