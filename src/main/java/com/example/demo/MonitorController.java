package com.example.demo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.IncidentView;
import com.example.demo.dto.MonitorRequest;
import com.example.demo.dto.MonitorView;
import com.example.demo.dto.PauseRequest;
import com.example.demo.exception.ApiException;

import jakarta.validation.Valid;

@RestController
public class MonitorController {

	private final MonitorService monitorService;
	private final String cronKey;

	public MonitorController(MonitorService monitorService, @Value("${monitor.cron-key:}") String cronKey) {
		this.monitorService = monitorService;
		this.cronKey = cronKey;
	}

	@GetMapping("/api/monitors")
	public List<MonitorView> list(@RequestAttribute(AuthFilter.USER_ID) Long userId) {
		return this.monitorService.list(userId);
	}

	@PostMapping("/api/monitors")
	public MonitorView create(@RequestAttribute(AuthFilter.USER_ID) Long userId, @Valid @RequestBody MonitorRequest body) {
		return this.monitorService.create(userId, body);
	}

	@PutMapping("/api/monitors/{id}")
	public MonitorView update(@RequestAttribute(AuthFilter.USER_ID) Long userId, @PathVariable("id") Long id,
			@Valid @RequestBody MonitorRequest body) {
		return this.monitorService.update(userId, id, body);
	}

	@PutMapping("/api/monitors/{id}/paused")
	public MonitorView setPaused(@RequestAttribute(AuthFilter.USER_ID) Long userId, @PathVariable("id") Long id,
			@RequestBody PauseRequest body) {
		return this.monitorService.setPaused(userId, id, body.paused());
	}

	@PostMapping("/api/monitors/{id}/check")
	public MonitorView checkNow(@RequestAttribute(AuthFilter.USER_ID) Long userId, @PathVariable("id") Long id) {
		return this.monitorService.checkNow(userId, id);
	}

	@DeleteMapping("/api/monitors/{id}")
	public ResponseEntity<Void> delete(@RequestAttribute(AuthFilter.USER_ID) Long userId, @PathVariable("id") Long id) {
		this.monitorService.delete(userId, id);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/api/incidents")
	public List<IncidentView> incidents(@RequestAttribute(AuthFilter.USER_ID) Long userId) {
		return this.monitorService.incidents(userId);
	}

	/** Devices on a private network call this themselves, e.g. with curl from cron. */
	@GetMapping("/hb/{token}")
	public Map<String, String> heartbeat(@PathVariable("token") String token) {
		if (!this.monitorService.heartbeat(token)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "Unknown heartbeat address.");
		}
		return Map.of("status", "ok");
	}

	/** Called every minute by Cloud Scheduler when the app is deployed to Cloud Run. */
	@PostMapping("/internal/run-checks")
	public Map<String, Integer> runChecks(@RequestHeader(name = "X-Cron-Key", required = false) String key) {
		boolean allowed = key != null && !this.cronKey.isBlank() && MessageDigest.isEqual(
				key.getBytes(StandardCharsets.UTF_8), this.cronKey.getBytes(StandardCharsets.UTF_8));
		if (!allowed) {
			throw new ApiException(HttpStatus.FORBIDDEN, "Not allowed.");
		}
		return Map.of("checked", this.monitorService.runDueChecks());
	}
}
