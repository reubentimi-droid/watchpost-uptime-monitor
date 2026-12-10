package com.example.demo.dto;

import java.util.List;

/**
 * What the dashboard needs to draw one monitor. Ids are strings so JavaScript never rounds them.
 * Status is UP, DOWN, PENDING (no result yet) or PAUSED. uptimePercent is null before the first check.
 */
public record MonitorView(
		String id,
		String name,
		String type,
		String target,
		long intervalMinutes,
		String status,
		Long statusSince,
		Long lastCheckedAt,
		Long lastLatencyMs,
		Long averageLatencyMs,
		String lastDetail,
		Double uptimePercent,
		List<CheckPoint> recent,
		List<DayPoint> days,
		String heartbeatPath) {

	public MonitorView {
		recent = List.copyOf(recent);
		days = List.copyOf(days);
	}

	/** One check result. */
	public record CheckPoint(long at, boolean up, long ms) {
	}

	/** Totals for one calendar day (yyyy-MM-dd). */
	public record DayPoint(String day, long total, long up) {
	}
}
