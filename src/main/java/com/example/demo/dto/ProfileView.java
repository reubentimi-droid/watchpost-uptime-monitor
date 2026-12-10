package com.example.demo.dto;

import com.example.demo.User;

/**
 * The parts of a User that are safe to send to the browser (never the password hash).
 */
public record ProfileView(String username, String firstName, String lastName, String email) {

	public static ProfileView of(User user) {
		return new ProfileView(user.getUsername(), user.getFirstName(), user.getLastName(), user.getEmail());
	}
}
