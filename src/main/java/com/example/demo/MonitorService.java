package com.example.demo;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.example.demo.dto.IncidentView;
import com.example.demo.dto.MonitorRequest;
import com.example.demo.dto.MonitorView;
import com.example.demo.dto.MonitorView.CheckPoint;
import com.example.demo.dto.MonitorView.DayPoint;
import com.example.demo.exception.ApiException;

/**
 * Manages monitors and incidents in Cloud Datastore and runs the checks.
 */
@Service
public class MonitorService {

	private static final Logger logger = LoggerFactory.getLogger(MonitorService.class);

	private static final int MAX_MONITORS = 20;
	private static final int MAX_INCIDENTS_SHOWN = 50;
	private static final long MINUTE_MS = 60_000;
	/** Timers never fire at exactly the right moment, so a check that is nearly due counts as due. */
	private static final long DUE_TOLERANCE_MS = 10_000;
	private static final long HEARTBEAT_GRACE_MS = MINUTE_MS;

	private static final String UP = "UP";
	private static final String DOWN = "DOWN";
	private static final String PENDING = "PENDING";
	private static final String PAUSED = "PAUSED";
	private static final String HEARTBEAT = "HEARTBEAT";

	private static final SecureRandom RANDOM = new SecureRandom();

	private final MonitorRepository monitorRepository;
	private final IncidentRepository incidentRepository;
	private final UptimeChecker checker;
	private final ZoneId zone;
	private final AtomicBoolean running = new AtomicBoolean();

	public MonitorService(
			MonitorRepository monitorRepository,
			IncidentRepository incidentRepository,
			UptimeChecker checker,
			@Value("${monitor.time-zone:America/Detroit}") String timeZone) {
		this.monitorRepository = monitorRepository;
		this.incidentRepository = incidentRepository;
		this.checker = checker;
		this.zone = ZoneId.of(timeZone);
	}

	// ------------------------------------------------------------------
	// What the dashboard calls
	// ------------------------------------------------------------------

	public List<MonitorView> list(Long ownerId) {
		List<MonitorView> views = new ArrayList<>();
		for (Monitor monitor : ownedBy(ownerId)) {
			views.add(view(monitor));
		}
		return views;
	}

	public MonitorView create(Long ownerId, MonitorRequest request) {
		if (this.monitorRepository.findByOwnerId(ownerId).size() >= MAX_MONITORS) {
			throw new ApiException(HttpStatus.CONFLICT, "You can watch up to " + MAX_MONITORS + " devices. Delete one first.");
		}
		Monitor monitor = new Monitor();
		monitor.setOwnerId(ownerId);
		monitor.setType(request.type());
		monitor.setCreatedAt(System.currentTimeMillis());
		monitor.setStatus(PENDING);
		if (HEARTBEAT.equals(request.type())) {
			byte[] bytes = new byte[16];
			RANDOM.nextBytes(bytes);
			monitor.setHeartbeatToken(HexFormat.of().formatHex(bytes));
		}
		applyEdits(monitor, request);
		return view(this.monitorRepository.save(monitor));
	}

	public MonitorView update(Long ownerId, Long id, MonitorRequest request) {
		Monitor monitor = owned(ownerId, id);
		if (!monitor.getType().equals(request.type())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "The check type cannot be changed. Add a new device instead.");
		}
		applyEdits(monitor, request);
		return view(this.monitorRepository.save(monitor));
	}

	public MonitorView setPaused(Long ownerId, Long id, boolean paused) {
		Monitor monitor = owned(ownerId, id);
		monitor.setPaused(paused);
		if (paused) {
			closeIncident(monitor, System.currentTimeMillis());
		}
		// Start fresh, so time spent paused is never counted as uptime or downtime
		monitor.setStatus(PENDING);
		monitor.setStatusSince(null);
		monitor.setLastCheckedAt(null);
		monitor.setLastHeartbeatAt(null);
		return view(this.monitorRepository.save(monitor));
	}

	public void delete(Long ownerId, Long id) {
		Monitor monitor = owned(ownerId, id);
		List<Incident> incidents = this.incidentRepository.findByMonitorId(id);
		if (!incidents.isEmpty()) {
			this.incidentRepository.deleteAll(incidents);
		}
		this.monitorRepository.delete(monitor);
	}

	public MonitorView checkNow(Long ownerId, Long id) {
		Monitor monitor = owned(ownerId, id);
		if (monitor.isPaused()) {
			throw new ApiException(HttpStatus.CONFLICT, "This device is paused. Resume it first.");
		}
		if (HEARTBEAT.equals(monitor.getType()) && monitor.getLastHeartbeatAt() == null) {
			throw new ApiException(HttpStatus.CONFLICT, "Still waiting for the first check-in from this device.");
		}
		runCheck(monitor);
		return view(owned(ownerId, id));
	}

	/** Newest first, with anything still ongoing at the top. */
	public List<IncidentView> incidents(Long ownerId) {
		List<Incident> incidents = new ArrayList<>(this.incidentRepository.findByOwnerId(ownerId));
		incidents.sort(Comparator.comparing((Incident i) -> i.getResolvedAt() != null)
				.thenComparing(Comparator.comparing(Incident::getStartedAt).reversed()));
		List<IncidentView> views = new ArrayList<>();
		for (Incident i : incidents.subList(0, Math.min(MAX_INCIDENTS_SHOWN, incidents.size()))) {
			views.add(new IncidentView(String.valueOf(i.getId()), String.valueOf(i.getMonitorId()), i.getMonitorName(),
					i.getCause(), i.getStartedAt(), i.getResolvedAt()));
		}
		return views;
	}

	/** Called by the device itself. Returns false when the token is unknown. */
	public boolean heartbeat(String token) {
		List<Monitor> matches = this.monitorRepository.findByHeartbeatToken(token);
		if (matches.isEmpty()) {
			return false;
		}
		Monitor monitor = matches.get(0);
		if (monitor.isPaused()) {
			return true;
		}
		long now = System.currentTimeMillis();
		monitor.setLastHeartbeatAt(now);
		if (UP.equals(monitor.getStatus())) {
			this.monitorRepository.save(monitor);
		} else {
			record(monitor, new UptimeChecker.Result(true, 0, "Checked in"), now);
		}
		return true;
	}

	// ------------------------------------------------------------------
	// Running checks
	// ------------------------------------------------------------------

	/** Checks every monitor that is due. Returns how many were checked. */
	public int runDueChecks() {
		if (!this.running.compareAndSet(false, true)) {
			return 0; // the previous round is still going
		}
		try {
			long now = System.currentTimeMillis();
			List<Monitor> due = new ArrayList<>();
			for (Monitor monitor : this.monitorRepository.findAll()) {
				if (isDue(monitor, now)) {
					due.add(monitor);
				}
			}
			// One virtual thread per check, so one slow device does not hold up the others.
			// Closing the executor waits for all of them to finish.
			try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
				for (Monitor monitor : due) {
					executor.execute(() -> runCheckSafely(monitor));
				}
			}
			return due.size();
		} finally {
			this.running.set(false);
		}
	}

	static boolean isDue(Monitor monitor, long now) {
		if (monitor.isPaused()) {
			return false;
		}
		if (HEARTBEAT.equals(monitor.getType()) && monitor.getLastHeartbeatAt() == null) {
			return false; // nothing to judge until the device has checked in once
		}
		return monitor.getLastCheckedAt() == null
				|| now - monitor.getLastCheckedAt() >= monitor.getIntervalMinutes() * MINUTE_MS - DUE_TOLERANCE_MS;
	}

	private void runCheckSafely(Monitor monitor) {
		try {
			runCheck(monitor);
		} catch (RuntimeException ex) {
			logger.error("Check failed to run for monitor {}", monitor.getId(), ex);
		}
	}

	private void runCheck(Monitor monitor) {
		UptimeChecker.Result result = null;
		if (!HEARTBEAT.equals(monitor.getType())) {
			result = this.checker.check(monitor.getType(), monitor.getTarget());
		}
		// The check can take several seconds. Reload so edits made meanwhile are not overwritten.
		Monitor fresh = this.monitorRepository.findById(monitor.getId()).orElse(null);
		if (fresh == null || fresh.isPaused()) {
			return;
		}
		long now = System.currentTimeMillis();
		if (result == null) {
			result = judgeHeartbeat(fresh, now);
		}
		record(fresh, result, now);
	}

	static UptimeChecker.Result judgeHeartbeat(Monitor monitor, long now) {
		Long last = monitor.getLastHeartbeatAt();
		boolean onTime = last != null && now - last <= monitor.getIntervalMinutes() * MINUTE_MS + HEARTBEAT_GRACE_MS;
		return new UptimeChecker.Result(onTime, 0, onTime ? "Checked in" : "Missed its check-in");
	}

	/** Saves one result, opening or resolving an incident when the status changes. */
	void record(Monitor monitor, UptimeChecker.Result result, long now) {
		String status = result.up() ? UP : DOWN;
		if (!status.equals(monitor.getStatus())) {
			monitor.setStatus(status);
			monitor.setStatusSince(now);
			logger.info("Monitor {} is now {}: {}", monitor.getId(), status, result.detail());
		}
		if (result.up()) {
			closeIncident(monitor, now);
		} else if (monitor.getOpenIncidentId() == null) {
			Incident incident = new Incident();
			incident.setMonitorId(monitor.getId());
			incident.setOwnerId(monitor.getOwnerId());
			incident.setMonitorName(monitor.getName());
			incident.setCause(result.detail());
			incident.setStartedAt(now);
			monitor.setOpenIncidentId(this.incidentRepository.save(incident).getId());
		}
		monitor.setLastCheckedAt(now);
		monitor.setLastLatencyMs(result.latencyMs());
		monitor.setLastDetail(result.detail());
		monitor.setRecentChecks(UptimeHistory.addCheck(
				monitor.getRecentChecks(), new CheckPoint(now, result.up(), result.latencyMs())));
		String today = Instant.ofEpochMilli(now).atZone(this.zone).toLocalDate().toString();
		monitor.setDailyStats(UptimeHistory.addToDay(monitor.getDailyStats(), today, result.up()));
		this.monitorRepository.save(monitor);
	}

	private void closeIncident(Monitor monitor, long now) {
		if (monitor.getOpenIncidentId() == null) {
			return;
		}
		this.incidentRepository.findById(monitor.getOpenIncidentId()).ifPresent(incident -> {
			incident.setResolvedAt(now);
			this.incidentRepository.save(incident);
		});
		monitor.setOpenIncidentId(null);
	}

	// ------------------------------------------------------------------
	// Live data handed to Gemini
	// ------------------------------------------------------------------

	/** Plain-text summary of everything this user monitors, for the AI prompt. */
	public String describeForAi(Long ownerId) {
		DateTimeFormatter time = DateTimeFormatter.ofPattern("MMM d yyyy, h:mm a z", Locale.US).withZone(this.zone);
		StringBuilder out = new StringBuilder("Current time: ").append(time.format(Instant.now())).append("\n\nDevices:\n");
		List<Monitor> monitors = ownedBy(ownerId);
		if (monitors.isEmpty()) {
			out.append("(none added yet)\n");
		}
		for (Monitor m : monitors) {
			MonitorView v = view(m);
			out.append("- ").append(v.name()).append(" [").append(v.type());
			if (!v.target().isEmpty()) {
				out.append(' ').append(v.target());
			}
			out.append("] status ").append(v.status());
			if (v.statusSince() != null) {
				out.append(" since ").append(time.format(Instant.ofEpochMilli(v.statusSince())));
			}
			out.append(", checked every ").append(v.intervalMinutes()).append(" min");
			if (v.uptimePercent() != null) {
				long checks = v.days().stream().mapToLong(DayPoint::total).sum();
				out.append(String.format(Locale.US, ", uptime %.2f%% over %d checks in %d day(s)",
						v.uptimePercent(), checks, v.days().size()));
			}
			if (v.averageLatencyMs() != null && !HEARTBEAT.equals(v.type())) {
				out.append(", average response ").append(v.averageLatencyMs()).append(" ms");
			}
			if (v.lastDetail() != null) {
				out.append(", last result: ").append(v.lastDetail());
			}
			out.append('\n');
		}
		out.append("\nIncidents (ongoing first, then newest):\n");
		List<IncidentView> incidents = incidents(ownerId);
		if (incidents.isEmpty()) {
			out.append("(none)\n");
		}
		for (IncidentView i : incidents.subList(0, Math.min(20, incidents.size()))) {
			out.append("- ").append(i.monitorName()).append(": ").append(i.cause())
					.append(", started ").append(time.format(Instant.ofEpochMilli(i.startedAt())));
			if (i.resolvedAt() == null) {
				out.append(", still down\n");
			} else {
				out.append(", resolved after ").append(Math.max(1, (i.resolvedAt() - i.startedAt()) / MINUTE_MS)).append(" min\n");
			}
		}
		return out.toString();
	}

	// ------------------------------------------------------------------

	private List<Monitor> ownedBy(Long ownerId) {
		List<Monitor> monitors = new ArrayList<>(this.monitorRepository.findByOwnerId(ownerId));
		monitors.sort(Comparator.comparing(Monitor::getCreatedAt));
		return monitors;
	}

	/** Someone else's monitor looks exactly like one that does not exist. */
	private Monitor owned(Long ownerId, Long id) {
		return this.monitorRepository.findById(id)
				.filter(monitor -> ownerId.equals(monitor.getOwnerId()))
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "That device no longer exists."));
	}

	private void applyEdits(Monitor monitor, MonitorRequest request) {
		monitor.setName(request.name().trim());
		monitor.setIntervalMinutes(request.intervalMinutes());
		monitor.setTarget(HEARTBEAT.equals(monitor.getType())
				? "" : this.checker.normalizeTarget(monitor.getType(), request.target()));
	}

	private static MonitorView view(Monitor m) {
		List<CheckPoint> recent = UptimeHistory.parseChecks(m.getRecentChecks());
		List<DayPoint> days = UptimeHistory.parseDays(m.getDailyStats());
		return new MonitorView(
				String.valueOf(m.getId()), m.getName(), m.getType(), m.getTarget() == null ? "" : m.getTarget(),
				m.getIntervalMinutes(), m.isPaused() ? PAUSED : m.getStatus(), m.getStatusSince(), m.getLastCheckedAt(),
				m.getLastLatencyMs(), UptimeHistory.averageLatency(recent), m.getLastDetail(),
				UptimeHistory.uptimePercent(days), recent, days,
				m.getHeartbeatToken() == null ? null : "/hb/" + m.getHeartbeatToken());
	}
}
