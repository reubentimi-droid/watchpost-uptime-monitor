package com.example.demo;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Locale;

import javax.net.ssl.SSLException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Performs the actual network checks: an HTTP(S) request, or opening a TCP port.
 */
@Component
public class UptimeChecker {

	/** detail is a short human explanation such as "HTTP 200" or "Connection refused". */
	public record Result(boolean up, long latencyMs, String detail) {
	}

	private static final Duration TIMEOUT = Duration.ofSeconds(10);
	private static final long RETRY_PAUSE_MS = 2000;
	private static final String PRIVATE_ADDRESS =
			"That is a private address, which the cloud cannot reach. Use a Heartbeat check for devices on your own network.";

	private final boolean allowPrivateTargets;
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(TIMEOUT)
			.followRedirects(HttpClient.Redirect.NEVER) // a redirect already proves the site is answering
			.build();

	public UptimeChecker(@Value("${monitor.allow-private-targets:false}") boolean allowPrivateTargets) {
		this.allowPrivateTargets = allowPrivateTargets;
	}

	/** Checks once, and once more after a short pause if that failed, so a single blip is not an outage. */
	public Result check(String type, String target) {
		Result first = checkOnce(type, target);
		if (first.up()) {
			return first;
		}
		try {
			Thread.sleep(RETRY_PAUSE_MS);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return first;
		}
		return checkOnce(type, target);
	}

	Result checkOnce(String type, String target) {
		long start = System.nanoTime();
		try {
			if ("TCP".equals(type)) {
				checkTcp(target);
				return new Result(true, elapsed(start), "Port open");
			}
			int code = checkHttp(target);
			return new Result(code < 400, elapsed(start), "HTTP " + code);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return new Result(false, elapsed(start), "Check interrupted");
		} catch (IOException | IllegalArgumentException ex) {
			return new Result(false, elapsed(start), explain(ex));
		}
	}

	private int checkHttp(String target) throws IOException, InterruptedException {
		URI uri = URI.create(target);
		resolveAllowed(uri.getHost());
		HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(TIMEOUT)
				.header("User-Agent", "Watchpost-Uptime-Monitor/1.0")
				.GET()
				.build();
		HttpResponse<InputStream> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
		response.body().close(); // only the status line matters, so do not download the page
		return response.statusCode();
	}

	private void checkTcp(String target) throws IOException {
		int colon = target.lastIndexOf(':');
		InetAddress address = resolveAllowed(target.substring(0, colon));
		int port = Integer.parseInt(target.substring(colon + 1));
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress(address, port), (int) TIMEOUT.toMillis());
		}
	}

	/**
	 * Resolves a host and refuses private/internal addresses. Without this, anyone with an account could
	 * use the server to probe Google Cloud's internal metadata service.
	 */
	private InetAddress resolveAllowed(String host) throws UnknownHostException {
		InetAddress[] addresses = InetAddress.getAllByName(host);
		if (!this.allowPrivateTargets) {
			for (InetAddress address : addresses) {
				if (isPrivate(address)) {
					throw new IllegalArgumentException(PRIVATE_ADDRESS);
				}
			}
		}
		return addresses[0];
	}

	static boolean isPrivate(InetAddress address) {
		byte[] b = address.getAddress();
		boolean carrierNat = b.length == 4 && (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64;
		boolean zeroNet = b.length == 4 && b[0] == 0;
		boolean uniqueLocalV6 = address instanceof Inet6Address && (b[0] & 0xFE) == 0xFC;
		return address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isLinkLocalAddress()
				|| address.isSiteLocalAddress() || address.isMulticastAddress()
				|| carrierNat || zeroNet || uniqueLocalV6;
	}

	/**
	 * Cleans up what the user typed and rejects anything that can never work.
	 * @throws IllegalArgumentException with a message to show the user
	 */
	public String normalizeTarget(String type, String rawTarget) {
		String target = rawTarget == null ? "" : rawTarget.trim();
		if (target.isEmpty()) {
			throw new IllegalArgumentException("Enter the address to check.");
		}
		String host = "TCP".equals(type) ? validateTcp(target) : null;
		if (host == null) {
			if (!target.contains("://")) {
				target = "https://" + target;
			}
			host = validateHttp(target);
		}
		try {
			resolveAllowed(host);
		} catch (UnknownHostException ex) {
			// Allowed: a name that does not resolve right now is simply "down"
			return target;
		}
		return target;
	}

	private static String validateHttp(String target) {
		try {
			URI uri = new URI(target);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			if (!("http".equals(scheme) || "https".equals(scheme)) || uri.getHost() == null || uri.getUserInfo() != null) {
				throw new IllegalArgumentException("Enter a web address like https://example.com");
			}
			return uri.getHost();
		} catch (URISyntaxException ex) {
			throw new IllegalArgumentException("Enter a web address like https://example.com", ex);
		}
	}

	private static String validateTcp(String target) {
		if (!target.matches("[A-Za-z0-9.-]+:\\d{1,5}")) {
			throw new IllegalArgumentException("Enter a host and port like db.example.com:5432");
		}
		int colon = target.lastIndexOf(':');
		int port = Integer.parseInt(target.substring(colon + 1));
		if (port < 1 || port > 65535) {
			throw new IllegalArgumentException("The port must be between 1 and 65535.");
		}
		return target.substring(0, colon);
	}

	private static String explain(Exception ex) {
		if (ex instanceof IllegalArgumentException) {
			return ex.getMessage();
		}
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof UnknownHostException || t instanceof java.nio.channels.UnresolvedAddressException) {
				return "Address not found (DNS)";
			}
			if (t instanceof HttpTimeoutException || t instanceof SocketTimeoutException) {
				return "Timed out after " + TIMEOUT.toSeconds() + " seconds";
			}
			if (t instanceof SSLException) {
				return "TLS certificate problem";
			}
			if (t instanceof ConnectException) {
				return "Connection refused";
			}
		}
		return "Connection failed";
	}

	private static long elapsed(long startNanos) {
		return Math.max(1, (System.nanoTime() - startNanos) / 1_000_000);
	}
}
