package com.example.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs due checks every 30 seconds while the app is running on a computer or in Cloud Shell.
 * On Cloud Run this is switched off: an idle service is frozen, so Cloud Scheduler calls
 * /internal/run-checks every minute instead (run.sh sets that up).
 */
@Component
public class MonitorScheduler {

	private static final Logger logger = LoggerFactory.getLogger(MonitorScheduler.class);

	private final MonitorService monitorService;
	private final boolean enabled;

	public MonitorScheduler(MonitorService monitorService, @Value("${monitor.scheduler.enabled:true}") boolean enabled) {
		this.monitorService = monitorService;
		this.enabled = enabled;
	}

	@Scheduled(initialDelay = 10_000, fixedDelay = 30_000)
	public void tick() {
		if (!this.enabled) {
			return;
		}
		int checked = this.monitorService.runDueChecks();
		logger.debug("Ran {} due check(s)", checked);
	}
}
