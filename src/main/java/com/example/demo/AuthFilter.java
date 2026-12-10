package com.example.demo;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Guards the whole site. Everything needs a signed-in user unless it is listed here as public.
 * Pages redirect to the login page; API calls get a 401.
 */
@Component
public class AuthFilter extends OncePerRequestFilter {

	public static final String COOKIE_NAME = "watchpost_session";
	public static final String USER_ID = "userId";

	private static final String LOGIN_PAGE = "/login.html";
	private static final String HOME_PAGE = "/monitors.html";

	private static final Set<String> PUBLIC_PATHS = Set.of(
			LOGIN_PAGE, "/signup.html", "/favicon.ico", "/error",
			"/api/auth/login", "/api/auth/register", "/api/auth/logout",
			"/internal/run-checks"); // protected by its own key, see MonitorController

	private final AccountService accountService;

	public AuthFilter(AccountService accountService) {
		this.accountService = accountService;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getServletPath();
		if (path.isEmpty()) {
			path = request.getRequestURI();
		}
		if (path.endsWith(".html")) {
			response.setHeader("Cache-Control", "no-store");
		}
		if (isPublic(path)) {
			chain.doFilter(request, response);
			return;
		}

		Optional<Long> userId = this.accountService.findUserIdBySession(readCookie(request));
		if (userId.isEmpty()) {
			if (path.startsWith("/api/") || path.startsWith("/ai/")) {
				response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
				response.setContentType("application/problem+json");
				response.getWriter().write("{\"status\":401,\"detail\":\"Sign in to continue.\"}");
			} else {
				redirect(response, LOGIN_PAGE);
			}
			return;
		}
		if ("/".equals(path) || "/index.html".equals(path)) {
			redirect(response, HOME_PAGE);
			return;
		}
		request.setAttribute(USER_ID, userId.get());
		chain.doFilter(request, response);
	}

	static boolean isPublic(String path) {
		return PUBLIC_PATHS.contains(path)
				|| path.startsWith("/css/")
				|| path.startsWith("/js/")
				|| path.startsWith("/fonts/")
				|| path.startsWith("/hb/"); // heartbeat check-ins are identified by a secret token
	}

	/** A relative Location header works behind the Cloud Shell and Cloud Run proxies; an absolute one may not. */
	private static void redirect(HttpServletResponse response, String location) {
		response.setHeader("Cache-Control", "no-store");
		response.setHeader("Location", location);
		response.setStatus(HttpServletResponse.SC_FOUND);
	}

	private static String readCookie(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return null;
		}
		for (Cookie cookie : cookies) {
			if (COOKIE_NAME.equals(cookie.getName())) {
				return cookie.getValue();
			}
		}
		return null;
	}
}
