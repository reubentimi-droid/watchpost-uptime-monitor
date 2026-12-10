package com.example.demo;

import org.springframework.data.annotation.Id;

import com.google.cloud.spring.data.datastore.core.mapping.Entity;
import com.google.cloud.spring.data.datastore.core.mapping.Unindexed;

/**
 * One outage: opened when a monitor goes down, resolved when it comes back.
 */
@Entity(name = "Incident")
public class Incident {

	@Id
	private Long id;

	private Long monitorId;
	private Long ownerId;
	private String monitorName;
	@Unindexed
	private String cause;

	private Long startedAt;
	private Long resolvedAt;

	public Long getId() {
		return this.id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getMonitorId() {
		return this.monitorId;
	}

	public void setMonitorId(Long monitorId) {
		this.monitorId = monitorId;
	}

	public Long getOwnerId() {
		return this.ownerId;
	}

	public void setOwnerId(Long ownerId) {
		this.ownerId = ownerId;
	}

	public String getMonitorName() {
		return this.monitorName;
	}

	public void setMonitorName(String monitorName) {
		this.monitorName = monitorName;
	}

	public String getCause() {
		return this.cause;
	}

	public void setCause(String cause) {
		this.cause = cause;
	}

	public Long getStartedAt() {
		return this.startedAt;
	}

	public void setStartedAt(Long startedAt) {
		this.startedAt = startedAt;
	}

	public Long getResolvedAt() {
		return this.resolvedAt;
	}

	public void setResolvedAt(Long resolvedAt) {
		this.resolvedAt = resolvedAt;
	}
}
