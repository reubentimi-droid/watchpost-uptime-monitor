package com.example.demo;

import java.util.ArrayList;
import java.util.List;

import com.example.demo.dto.MonitorView.CheckPoint;
import com.example.demo.dto.MonitorView.DayPoint;

/**
 * Reads and writes the compact check history stored on a Monitor.
 * recentChecks: "epochMillis,1 or 0,latencyMs;..." (oldest first, last 60 checks)
 * dailyStats:   "yyyy-MM-dd,total,up;..."          (oldest first, last 90 days)
 */
public final class UptimeHistory {

	static final int MAX_CHECKS = 60;
	static final int MAX_DAYS = 90;

	private UptimeHistory() {
	}

	public static List<CheckPoint> parseChecks(String stored) {
		List<CheckPoint> checks = new ArrayList<>();
		for (String[] parts : split(stored)) {
			checks.add(new CheckPoint(Long.parseLong(parts[0]), "1".equals(parts[1]), Long.parseLong(parts[2])));
		}
		return checks;
	}

	public static List<DayPoint> parseDays(String stored) {
		List<DayPoint> days = new ArrayList<>();
		for (String[] parts : split(stored)) {
			days.add(new DayPoint(parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2])));
		}
		return days;
	}

	public static String addCheck(String stored, CheckPoint check) {
		List<CheckPoint> checks = parseChecks(stored);
		checks.add(check);
		StringBuilder out = new StringBuilder();
		for (CheckPoint c : lastN(checks, MAX_CHECKS)) {
			out.append(c.at()).append(',').append(c.up() ? 1 : 0).append(',').append(c.ms()).append(';');
		}
		return out.toString();
	}

	public static String addToDay(String stored, String day, boolean up) {
		List<DayPoint> days = parseDays(stored);
		long total = 1;
		long upCount = up ? 1 : 0;
		if (!days.isEmpty() && days.get(days.size() - 1).day().equals(day)) {
			DayPoint today = days.remove(days.size() - 1);
			total += today.total();
			upCount += today.up();
		}
		days.add(new DayPoint(day, total, upCount));
		StringBuilder out = new StringBuilder();
		for (DayPoint d : lastN(days, MAX_DAYS)) {
			out.append(d.day()).append(',').append(d.total()).append(',').append(d.up()).append(';');
		}
		return out.toString();
	}

	/** Successful checks divided by all checks, as a percentage. Null when nothing has been checked. */
	public static Double uptimePercent(List<DayPoint> days) {
		long total = 0;
		long up = 0;
		for (DayPoint d : days) {
			total += d.total();
			up += d.up();
		}
		return total == 0 ? null : Double.valueOf(100.0 * up / total);
	}

	/** Average response time of the recent successful checks. Null when there are none. */
	public static Long averageLatency(List<CheckPoint> checks) {
		long sum = 0;
		long count = 0;
		for (CheckPoint c : checks) {
			if (c.up()) {
				sum += c.ms();
				count++;
			}
		}
		return count == 0 ? null : Long.valueOf(sum / count);
	}

	private static List<String[]> split(String stored) {
		List<String[]> rows = new ArrayList<>();
		if (stored == null || stored.isEmpty()) {
			return rows;
		}
		for (String row : stored.split(";")) {
			String[] parts = row.split(",");
			if (parts.length == 3) {
				rows.add(parts);
			}
		}
		return rows;
	}

	private static <T> List<T> lastN(List<T> items, int n) {
		return items.subList(Math.max(0, items.size() - n), items.size());
	}
}
