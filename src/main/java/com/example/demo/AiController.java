package com.example.demo;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.AiResponse;
import com.example.demo.dto.ChatRequest;
import com.example.demo.dto.ReportRequest;
import com.example.demo.dto.ReportView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/ai")
public class AiController {

	private static final Logger logger = LoggerFactory.getLogger(AiController.class);

	private final BackendService backendService;

	public AiController(BackendService backendService) {
		this.backendService = backendService;
	}

	/**
	 * Multi-turn chat with explicit USER and ASSISTANT roles, answered from the user's live monitor data.
	 */
	@PostMapping("/chat")
	public ResponseEntity<AiResponse> chat(
			@RequestAttribute(AuthFilter.USER_ID) Long userId, @Valid @RequestBody ChatRequest request) {
		logger.info("Processing chat request with {} message(s) in history", request.messages().size());
		return ResponseEntity.ok(backendService.chat(userId, request.messages()));
	}

	/**
	 * Writes a health report with Gemini and saves it to Datastore.
	 */
	@PostMapping("/report")
	public ResponseEntity<ReportView> generateReport(
			@RequestAttribute(AuthFilter.USER_ID) Long userId, @Valid @RequestBody ReportRequest request) {
		logger.info("Generating health report");
		return ResponseEntity.ok(backendService.generateReport(userId, request));
	}

	@GetMapping("/reports")
	public List<ReportView> getReports(@RequestAttribute(AuthFilter.USER_ID) Long userId) {
		return backendService.getReports(userId);
	}
}
