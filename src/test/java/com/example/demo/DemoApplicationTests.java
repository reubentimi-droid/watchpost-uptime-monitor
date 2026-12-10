package com.example.demo;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.demo.dto.AiResponse;
import com.example.demo.dto.ChatMessage;
import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.MonitorView.CheckPoint;
import com.example.demo.dto.MonitorView.DayPoint;
import com.example.demo.dto.RegisterRequest;
import com.example.demo.dto.ReportRequest;
import com.example.demo.dto.ReportView;
import com.example.demo.exception.ApiException;
import com.example.demo.exception.GlobalExceptionHandler;

import jakarta.servlet.http.Cookie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoApplicationTests {

	private static final Long USER = 7L;

	private ChatModel chatModel;
	private UserRepository userRepository;
	private AuthSessionRepository sessionRepository;
	private MonitorRepository monitorRepository;
	private IncidentRepository incidentRepository;
	private ReportRepository reportRepository;
	private AccountService accountService;
	private MonitorService monitorService;
	private BackendService backendService;
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		chatModel = Mockito.mock(ChatModel.class);
		userRepository = Mockito.mock(UserRepository.class);
		sessionRepository = Mockito.mock(AuthSessionRepository.class);
		monitorRepository = Mockito.mock(MonitorRepository.class);
		incidentRepository = Mockito.mock(IncidentRepository.class);
		reportRepository = Mockito.mock(ReportRepository.class);

		accountService = new AccountService(userRepository, sessionRepository);
		monitorService = new MonitorService(monitorRepository, incidentRepository, new UptimeChecker(false), "America/Detroit");
		backendService = new BackendService(chatModel, monitorService, reportRepository, "gemini-3.8-flash");
		mockMvc = MockMvcBuilders
				.standaloneSetup(new AccountController(accountService), new MonitorController(monitorService, "secret"),
						new AiController(backendService))
				.setControllerAdvice(new GlobalExceptionHandler())
				.build();
	}

	private static ChatResponse reply(String text) {
		return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
	}

	private static Monitor monitor(String status) {
		Monitor monitor = new Monitor();
		monitor.setId(1L);
		monitor.setOwnerId(USER);
		monitor.setName("Website");
		monitor.setType("HTTP");
		monitor.setTarget("https://example.com");
		monitor.setIntervalMinutes(5L);
		monitor.setStatus(status);
		monitor.setCreatedAt(1L);
		return monitor;
	}

	// ---------------------------------------------------------------- accounts

	@Test
	void passwordsAreHashedAndVerified() {
		String hash = PasswordHasher.hash("correct horse");
		assertThat(hash).doesNotContain("correct horse");
		assertThat(PasswordHasher.matches("correct horse", hash)).isTrue();
		assertThat(PasswordHasher.matches("wrong horse", hash)).isFalse();
		assertThat(PasswordHasher.matches("x", null)).isFalse();
	}

	@Test
	void registerSavesProfileButNeverThePassword() {
		accountService.register(new RegisterRequest(" Jane ", "Doe", "Jane@Example.com", "JaneD", "password1"));

		ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(captor.capture());
		User saved = captor.getValue();
		assertThat(saved.getFirstName()).isEqualTo("Jane");
		assertThat(saved.getLastName()).isEqualTo("Doe");
		assertThat(saved.getEmail()).isEqualTo("jane@example.com");
		assertThat(saved.getUsername()).isEqualTo("janed");
		assertThat(saved.getPasswordHash()).doesNotContain("password1");
	}

	@Test
	void duplicateUsernameAndWrongPasswordAreRefused() {
		User user = new User();
		user.setId(USER);
		user.setUsername("jane");
		user.setPasswordHash(PasswordHasher.hash("password1"));
		when(userRepository.findByUsername("jane")).thenReturn(List.of(user));

		assertThatThrownBy(() -> accountService.register(new RegisterRequest("J", "D", "j@d.com", "Jane", "password1")))
				.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> accountService.authenticate(new LoginRequest("jane", "nope")))
				.isInstanceOf(ApiException.class);
		assertThat(accountService.authenticate(new LoginRequest("JANE", "password1"))).isSameAs(user);
	}

	@Test
	void registerRejectsBadInput() throws Exception {
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"firstName":"J","lastName":"D","email":"not-an-email","username":"jane","password":"password1"}
				"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.title").value("Invalid Request Parameters"));
	}

	@Test
	void filterRedirectsPagesAndRejectsApiCallsWhenSignedOut() throws Exception {
		AuthFilter filter = new AuthFilter(accountService);

		MockHttpServletResponse page = new MockHttpServletResponse();
		filter.doFilter(new MockHttpServletRequest("GET", "/monitors.html"), page, new MockFilterChain());
		assertThat(page.getStatus()).isEqualTo(302);
		assertThat(page.getHeader("Location")).isEqualTo("/login.html");

		MockHttpServletResponse apiCall = new MockHttpServletResponse();
		filter.doFilter(new MockHttpServletRequest("POST", "/ai/chat"), apiCall, new MockFilterChain());
		assertThat(apiCall.getStatus()).isEqualTo(401);

		MockHttpServletResponse login = new MockHttpServletResponse();
		filter.doFilter(new MockHttpServletRequest("GET", "/login.html"), login, new MockFilterChain());
		assertThat(login.getStatus()).isEqualTo(200);
	}

	@Test
	void filterLetsSignedInUsersThrough() throws Exception {
		AuthSession session = new AuthSession();
		session.setUserId(USER);
		session.setExpiresAt(System.currentTimeMillis() + 60_000);
		when(sessionRepository.findById(any(String.class))).thenReturn(Optional.of(session));

		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/monitors.html");
		request.setCookies(new Cookie(AuthFilter.COOKIE_NAME, "token"));
		MockHttpServletResponse response = new MockHttpServletResponse();
		new AuthFilter(accountService).doFilter(request, response, new MockFilterChain());
		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(request.getAttribute(AuthFilter.USER_ID)).isEqualTo(USER);
	}

	// ---------------------------------------------------------------- monitoring

	@Test
	void historyTracksUptimeAndStaysWithinItsLimit() {
		String checks = "";
		for (int i = 0; i < 100; i++) {
			checks = UptimeHistory.addCheck(checks, new CheckPoint(i, true, 50));
		}
		assertThat(UptimeHistory.parseChecks(checks)).hasSize(UptimeHistory.MAX_CHECKS);
		assertThat(UptimeHistory.averageLatency(UptimeHistory.parseChecks(checks))).isEqualTo(50L);

		String days = UptimeHistory.addToDay(null, "2026-12-01", true);
		days = UptimeHistory.addToDay(days, "2026-12-01", false);
		days = UptimeHistory.addToDay(days, "2026-12-02", true);
		days = UptimeHistory.addToDay(days, "2026-12-02", true);
		List<DayPoint> parsed = UptimeHistory.parseDays(days);
		assertThat(parsed).hasSize(2);
		assertThat(UptimeHistory.uptimePercent(parsed)).isEqualTo(75.0);
		assertThat(UptimeHistory.uptimePercent(List.of())).isNull();
	}

	@Test
	void failureOpensAnIncidentAndRecoveryResolvesIt() {
		Incident saved = new Incident();
		saved.setId(99L);
		when(incidentRepository.save(any(Incident.class))).thenReturn(saved);
		when(incidentRepository.findById(99L)).thenReturn(Optional.of(saved));
		Monitor monitor = monitor("UP");

		monitorService.record(monitor, new UptimeChecker.Result(false, 10, "HTTP 500"), 1_000L);
		assertThat(monitor.getStatus()).isEqualTo("DOWN");
		assertThat(monitor.getOpenIncidentId()).isEqualTo(99L);

		monitorService.record(monitor, new UptimeChecker.Result(true, 10, "HTTP 200"), 2_000L);
		assertThat(monitor.getStatus()).isEqualTo("UP");
		assertThat(monitor.getOpenIncidentId()).isNull();
		assertThat(saved.getResolvedAt()).isEqualTo(2_000L);
	}

	@Test
	void checksRunOnlyWhenDue() {
		Monitor monitor = monitor("UP");
		assertThat(MonitorService.isDue(monitor, 0)).isTrue();
		monitor.setLastCheckedAt(0L);
		assertThat(MonitorService.isDue(monitor, 60_000)).isFalse();
		assertThat(MonitorService.isDue(monitor, 300_000)).isTrue();
		monitor.setPaused(true);
		assertThat(MonitorService.isDue(monitor, 300_000)).isFalse();
	}

	@Test
	void privateAddressesAreRefused() throws Exception {
		assertThat(UptimeChecker.isPrivate(InetAddress.getByName("169.254.169.254"))).isTrue();
		assertThat(UptimeChecker.isPrivate(InetAddress.getByName("192.168.1.1"))).isTrue();
		assertThat(UptimeChecker.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
		UptimeChecker checker = new UptimeChecker(false);
		assertThatThrownBy(() -> checker.normalizeTarget("HTTP", "http://127.0.0.1"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> checker.normalizeTarget("TCP", "no-port"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void usersCannotTouchEachOthersMonitors() {
		when(monitorRepository.findById(1L)).thenReturn(Optional.of(monitor("UP")));
		assertThatThrownBy(() -> monitorService.delete(8L, 1L)).isInstanceOf(ApiException.class);
	}

	@Test
	void cronEndpointNeedsTheKey() throws Exception {
		mockMvc.perform(post("/internal/run-checks")).andExpect(status().isForbidden());
		mockMvc.perform(post("/internal/run-checks").header("X-Cron-Key", "wrong")).andExpect(status().isForbidden());
	}

	// ---------------------------------------------------------------- AI

	@Test
	void chatSendsLiveDataAndKeepsRoles() {
		when(monitorRepository.findByOwnerId(USER)).thenReturn(List.of(monitor("DOWN")));
		when(chatModel.call(any(Prompt.class))).thenReturn(reply("**Website** is down <script>alert(1)</script>"));

		List<ChatMessage> history = new ArrayList<>();
		history.add(new ChatMessage(ChatMessage.Role.USER, "Hi"));
		history.add(new ChatMessage(ChatMessage.Role.ASSISTANT, "Hello"));
		history.add(new ChatMessage(ChatMessage.Role.USER, "What is down?"));
		AiResponse response = backendService.chat(USER, history);

		assertThat(response.html()).contains("<strong>Website</strong>").doesNotContain("<script>");
		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).call(captor.capture());
		List<Message> sent = captor.getValue().getInstructions();
		assertThat(sent).hasSize(4);
		assertThat(sent.get(0)).isInstanceOf(SystemMessage.class);
		assertThat(sent.get(0).getText()).contains("Website [HTTP https://example.com] status DOWN");
		assertThat(sent.get(1)).isInstanceOf(UserMessage.class);
		assertThat(sent.get(2)).isInstanceOf(AssistantMessage.class);
	}

	@Test
	void reportIsWrittenByTheModelAndSaved() {
		when(chatModel.call(any(Prompt.class))).thenReturn(reply("## Summary"));
		when(reportRepository.save(any(Report.class))).thenAnswer(call -> call.getArgument(0));

		ReportView view = backendService.generateReport(USER, new ReportRequest(null, "Outages"));

		assertThat(view.title()).isEqualTo("Outages");
		assertThat(view.html()).contains("<h2>Summary</h2>");
		ArgumentCaptor<Report> captor = ArgumentCaptor.forClass(Report.class);
		verify(reportRepository).save(captor.capture());
		assertThat(captor.getValue().getOwnerId()).isEqualTo(USER);
	}

	@Test
	void aiFailureReturnsAReadableError() throws Exception {
		when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("quota exceeded"));
		mockMvc.perform(post("/ai/chat").requestAttr(AuthFilter.USER_ID, USER)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"messages":[{"role":"USER","content":"Hi"}]}
						"""))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.title").value("AI Service Error"));
	}

	@Test
	void chatRejectsEmptyHistory() throws Exception {
		mockMvc.perform(post("/ai/chat").requestAttr(AuthFilter.USER_ID, USER)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"messages":[]}
						"""))
				.andExpect(status().isBadRequest());
	}
}
