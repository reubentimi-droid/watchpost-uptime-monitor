package com.example.demo;

import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.ProfileRequest;
import com.example.demo.dto.ProfileView;
import com.example.demo.dto.RegisterRequest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
public class AccountController {

	private final AccountService accountService;

	public AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	/** Creates the account, saves the profile to Datastore and signs the user in. */
	@PostMapping("/auth/register")
	public ResponseEntity<ProfileView> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
		return signIn(this.accountService.register(body), request);
	}

	@PostMapping("/auth/login")
	public ResponseEntity<ProfileView> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
		return signIn(this.accountService.authenticate(body), request);
	}

	@PostMapping("/auth/logout")
	public ResponseEntity<Void> logout(
			@CookieValue(name = AuthFilter.COOKIE_NAME, required = false) String token, HttpServletRequest request) {
		this.accountService.endSession(token);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, sessionCookie("", Duration.ZERO, request))
				.build();
	}

	@GetMapping("/profile")
	public ProfileView getProfile(@RequestAttribute(AuthFilter.USER_ID) Long userId) {
		return ProfileView.of(this.accountService.getUser(userId));
	}

	@PutMapping("/profile")
	public ProfileView updateProfile(
			@RequestAttribute(AuthFilter.USER_ID) Long userId, @Valid @RequestBody ProfileRequest body) {
		return ProfileView.of(this.accountService.updateProfile(userId, body));
	}

	private ResponseEntity<ProfileView> signIn(User user, HttpServletRequest request) {
		String token = this.accountService.startSession(user);
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, sessionCookie(token, AccountService.SESSION_LENGTH, request))
				.body(ProfileView.of(user));
	}

	/** HttpOnly keeps scripts away from the token; SameSite=Lax stops other sites from using it. */
	private static String sessionCookie(String value, Duration maxAge, HttpServletRequest request) {
		boolean https = request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
		return ResponseCookie.from(AuthFilter.COOKIE_NAME, value)
				.httpOnly(true)
				.secure(https)
				.sameSite("Lax")
				.path("/")
				.maxAge(maxAge)
				.build()
				.toString();
	}
}
