package com.example.demo;

import org.springframework.data.annotation.Id;

import com.google.cloud.spring.data.datastore.core.mapping.Entity;
import com.google.cloud.spring.data.datastore.core.mapping.Unindexed;

/**
 * One device, website or service being watched, plus its check history.
 * Timestamps are epoch milliseconds. History is kept on the entity in a compact text
 * form (see UptimeHistory) so one check costs one Datastore write.
 */
@Entity(name = "Monitor")
public class Monitor {

	@Id
	private Long id;

	private Long ownerId;
	private String name;
	private String type;
	private String target;
	private Long intervalMinutes;
	private boolean paused;
	private String status;
	private Long statusSince;
	private Long createdAt;
	private Long lastCheckedAt;
	private Long lastLatencyMs;
	@Unindexed
	private String lastDetail;

	private Long openIncidentId;
	private String heartbeatToken;
	private Long lastHeartbeatAt;
	@Unindexed
	private String recentChecks;

	@Unindexed
	private String dailyStats;

	public Long getId() {
		return this.id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getOwnerId() {
		return this.ownerId;
	}

	public void setOwnerId(Long ownerId) {
		this.ownerId = ownerId;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getType() {
		return this.type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public String getTarget() {
		return this.target;
	}

	public void setTarget(String target) {
		this.target = target;
	}

	public Long getIntervalMinutes() {
		return this.intervalMinutes;
	}

	public void setIntervalMinutes(Long intervalMinutes) {
		this.intervalMinutes = intervalMinutes;
	}

	public boolean isPaused() {
		return this.paused;
	}

	public void setPaused(boolean paused) {
		this.paused = paused;
	}

	public String getStatus() {
		return this.status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public Long getStatusSince() {
		return this.statusSince;
	}

	public void setStatusSince(Long statusSince) {
		this.statusSince = statusSince;
	}

	public Long getCreatedAt() {
		return this.createdAt;
	}

	public void setCreatedAt(Long createdAt) {
		this.createdAt = createdAt;
	}

	public Long getLastCheckedAt() {
		return this.lastCheckedAt;
	}

	public void setLastCheckedAt(Long lastCheckedAt) {
		this.lastCheckedAt = lastCheckedAt;
	}

	public Long getLastLatencyMs() {
		return this.lastLatencyMs;
	}

	public void setLastLatencyMs(Long lastLatencyMs) {
		this.lastLatencyMs = lastLatencyMs;
	}

	public String getLastDetail() {
		return this.lastDetail;
	}

	public void setLastDetail(String lastDetail) {
		this.lastDetail = lastDetail;
	}

	public Long getOpenIncidentId() {
		return this.openIncidentId;
	}

	public void setOpenIncidentId(Long openIncidentId) {
		this.openIncidentId = openIncidentId;
	}

	public String getHeartbeatToken() {
		return this.heartbeatToken;
	}

	public void setHeartbeatToken(String heartbeatToken) {
		this.heartbeatToken = heartbeatToken;
	}

	public Long getLastHeartbeatAt() {
		return this.lastHeartbeatAt;
	}

	public void setLastHeartbeatAt(Long lastHeartbeatAt) {
		this.lastHeartbeatAt = lastHeartbeatAt;
	}

	public String getRecentChecks() {
		return this.recentChecks;
	}

	public void setRecentChecks(String recentChecks) {
		this.recentChecks = recentChecks;
	}

	public String getDailyStats() {
		return this.dailyStats;
	}

	public void setDailyStats(String dailyStats) {
		this.dailyStats = dailyStats;
	}
}
