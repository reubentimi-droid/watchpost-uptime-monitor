package com.example.demo;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted PBKDF2 password hashing. Stored form is "iterations:salt:hash".
 */
public final class PasswordHasher {

	private static final int ITERATIONS = 310_000;
	private static final int SALT_BYTES = 16;
	private static final int KEY_BITS = 256;
	private static final SecureRandom RANDOM = new SecureRandom();

	private PasswordHasher() {
	}

	public static String hash(String password) {
		byte[] salt = new byte[SALT_BYTES];
		RANDOM.nextBytes(salt);
		byte[] key = derive(password, salt, ITERATIONS);
		Base64.Encoder encoder = Base64.getEncoder();
		return ITERATIONS + ":" + encoder.encodeToString(salt) + ":" + encoder.encodeToString(key);
	}

	public static boolean matches(String password, String stored) {
		if (password == null || stored == null) {
			return false;
		}
		String[] parts = stored.split(":");
		if (parts.length != 3) {
			return false;
		}
		Base64.Decoder decoder = Base64.getDecoder();
		byte[] actual = derive(password, decoder.decode(parts[1]), Integer.parseInt(parts[0]));
		// Constant-time comparison, so response time does not leak how much matched
		return MessageDigest.isEqual(actual, decoder.decode(parts[2]));
	}

	private static byte[] derive(String password, byte[] salt, int iterations) {
		try {
			PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Password hashing is unavailable", ex);
		}
	}
}
