package com.example.demo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.ProfileRequest;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.exception.ApiException;

/**
 * Sign up, sign in, sign out and profile details. Everything is stored in Cloud Datastore.
 */
@Service
public class AccountService {

	public static final Duration SESSION_LENGTH = Duration.ofDays(7);

	private static final SecureRandom RANDOM = new SecureRandom();

	private final UserRepository userRepository;
	private final AuthSessionRepository sessionRepository;

	public AccountService(UserRepository userRepository, AuthSessionRepository sessionRepository) {
		this.userRepository = userRepository;
		this.sessionRepository = sessionRepository;
	}

	public User register(RegisterRequest request) {
		String username = normalize(request.username());
		String email = normalize(request.email());
		if (!this.userRepository.findByUsername(username).isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "That username is taken. Choose another one.");
		}
		if (!this.userRepository.findByEmail(email).isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "An account with that email already exists. Sign in instead.");
		}
		User user = new User();
		user.setFirstName(request.firstName().trim());
		user.setLastName(request.lastName().trim());
		user.setEmail(email);
		user.setUsername(username);
		user.setPasswordHash(PasswordHasher.hash(request.password()));
		user.setCreatedAt(System.currentTimeMillis());
		return this.userRepository.save(user);
	}

	public User authenticate(LoginRequest request) {
		List<User> matches = this.userRepository.findByUsername(normalize(request.username()));
		if (matches.isEmpty() || !PasswordHasher.matches(request.password(), matches.get(0).getPasswordHash())) {
			// Same message either way, so nobody can probe which usernames exist
			throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong username or password.");
		}
		return matches.get(0);
	}

	/** Starts a session and returns the token to put in the browser's cookie. */
	public String startSession(User user) {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String token = HexFormat.of().formatHex(bytes);
		AuthSession session = new AuthSession();
		session.setId(sha256(token));
		session.setUserId(user.getId());
		session.setExpiresAt(System.currentTimeMillis() + SESSION_LENGTH.toMillis());
		this.sessionRepository.save(session);
		return token;
	}

	public Optional<Long> findUserIdBySession(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		return this.sessionRepository.findById(sha256(token))
				.filter(session -> session.getExpiresAt() > System.currentTimeMillis())
				.map(AuthSession::getUserId);
	}

	public void endSession(String token) {
		if (token != null && !token.isBlank()) {
			this.sessionRepository.deleteById(sha256(token));
		}
	}

	public User getUser(Long userId) {
		return this.userRepository.findById(userId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "That account no longer exists."));
	}

	public User updateProfile(Long userId, ProfileRequest request) {
		User user = getUser(userId);
		String email = normalize(request.email());
		boolean emailTaken = this.userRepository.findByEmail(email).stream()
				.anyMatch(other -> !other.getId().equals(userId));
		if (emailTaken) {
			throw new ApiException(HttpStatus.CONFLICT, "Another account already uses that email.");
		}
		user.setFirstName(request.firstName().trim());
		user.setLastName(request.lastName().trim());
		user.setEmail(email);
		return this.userRepository.save(user);
	}

	private static String normalize(String value) {
		return value.trim().toLowerCase(Locale.ROOT);
	}

	private static String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is unavailable", ex);
		}
	}
}
