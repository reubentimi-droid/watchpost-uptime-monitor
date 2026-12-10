package com.example.demo;

import org.springframework.data.annotation.Id;

import com.google.cloud.spring.data.datastore.core.mapping.Entity;

/**
 * A signed-in browser. The id is the SHA-256 of the cookie token, so a copy of the
 * database cannot be used to sign in. Kept in Datastore (not server memory) because
 * Cloud Run can run several instances and restart them at any time.
 */
@Entity(name = "Session")
public class AuthSession {

	@Id
	private String id;

	private Long userId;
	private Long expiresAt;

	public String getId() {
		return this.id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public Long getUserId() {
		return this.userId;
	}

	public void setUserId(Long userId) {
		this.userId = userId;
	}

	public Long getExpiresAt() {
		return this.expiresAt;
	}

	public void setExpiresAt(Long expiresAt) {
		this.expiresAt = expiresAt;
	}
}
