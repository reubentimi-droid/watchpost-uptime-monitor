package com.example.demo.dto;

/** One outage. resolvedAt is null while it is still going on. */
public record IncidentView(String id, String monitorId, String monitorName, String cause, long startedAt, Long resolvedAt) {
}
