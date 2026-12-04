package com.portfolio.stockflow.member.controller;

import com.jayway.jsonpath.JsonPath;
import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.member.service.MemberService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class SessionAuthenticationTest {

    private static final String EMAIL = "session@example.com";
    private static final String PASSWORD = "StockFlow-session-2026!";

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberService memberService;

    @Autowired
    private MemberRepository memberRepository;

    @BeforeEach
    void createTestMember() {
        memberService.signup(new SignupRequest(EMAIL, PASSWORD, "세션 테스터"));
    }

    @AfterEach
    void cleanTestMember() {
        memberRepository.findByEmail(EMAIL).ifPresent(memberRepository::delete);
    }

    @Test
    void loginPersistsSessionAndLogoutClearsAuthentication() throws Exception {
        SessionCsrf beforeLogin = fetchCsrf(null);
        String originalSessionId = beforeLogin.session().getId();

        MvcResult login = performLogin(beforeLogin, EMAIL, PASSWORD)
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(EMAIL).withRoles("USER"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);
        assertNotEquals(originalSessionId, session.getId());

        mockMvc.perform(get("/api/products").session(session))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(EMAIL));

        SessionCsrf afterLogin = fetchCsrf(session);
        mockMvc.perform(post("/api/auth/logout")
                        .session(session)
                        .header(afterLogin.headerName(), afterLogin.token()))
                .andExpect(status().isNoContent())
                .andExpect(unauthenticated());

        assertTrue(session.isInvalid());
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SESSION@EXAMPLE.COM", "  session@example.com  "})
    void normalizesEmailDuringFormLogin(String email) throws Exception {
        performLogin(fetchCsrf(null), email, PASSWORD)
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(EMAIL).withRoles("USER"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-password", "", " StockFlow-session-2026!"})
    void rejectsIncorrectPasswordWithoutCreatingAuthentication(String password) throws Exception {
        SessionCsrf csrf = fetchCsrf(null);
        performLogin(csrf, EMAIL, password)
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
        mockMvc.perform(get("/api/products").session(csrf.session()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsUnknownEmail() throws Exception {
        performLogin(fetchCsrf(null), "unknown-session@example.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @Test
    void rejectsMissingCredentials() throws Exception {
        SessionCsrf csrf = fetchCsrf(null);
        mockMvc.perform(post("/api/auth/login")
                        .session(csrf.session())
                        .header(csrf.headerName(), csrf.token())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @Test
    void rejectsLoginWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", EMAIL).param("password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(unauthenticated());
    }

    @Test
    void rejectsLogoutWithoutCsrfAndKeepsSessionAuthenticated() throws Exception {
        MockHttpSession session = loginSession();
        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/products").session(session))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(EMAIL));
    }

    @Test
    void requiresFreshCsrfTokenAfterLogin() throws Exception {
        SessionCsrf beforeLogin = fetchCsrf(null);
        performLogin(beforeLogin, EMAIL, PASSWORD).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/logout")
                        .session(beforeLogin.session())
                        .header(beforeLogin.headerName(), beforeLogin.token()))
                .andExpect(status().isForbidden());

        SessionCsrf refreshed = fetchCsrf(beforeLogin.session());
        mockMvc.perform(post("/api/auth/logout")
                        .session(refreshed.session())
                        .header(refreshed.headerName(), refreshed.token()))
                .andExpect(status().isNoContent())
                .andExpect(unauthenticated());
    }

    @Test
    void getRequestDoesNotLogOutMember() throws Exception {
        MockHttpSession session = loginSession();
        mockMvc.perform(get("/api/auth/logout").session(session))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products").session(session))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(EMAIL));
    }

    @Test
    void returnsUnauthorizedInsteadOfRedirectForHtmlClient() throws Exception {
        mockMvc.perform(get("/api/products").accept(MediaType.TEXT_HTML))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsPasswordSuffixBeyondBcryptLimitDuringFormLogin() throws Exception {
        String email = "session-byte-limit@example.com";
        String password = "가".repeat(24);
        memberService.signup(new SignupRequest(email, password, "바이트 테스터"));
        try {
            performLogin(fetchCsrf(null), email, password + "x")
                    .andExpect(status().isUnauthorized())
                    .andExpect(unauthenticated());
            performLogin(fetchCsrf(null), email, password)
                    .andExpect(status().isNoContent())
                    .andExpect(authenticated().withUsername(email));
        } finally {
            memberRepository.findByEmail(email).ifPresent(memberRepository::delete);
        }
    }

    @Test
    void realHttpCookiesRotateOnLoginAndCannotBeReusedAfterLogout() throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        try (HttpClient client = HttpClient.newBuilder()
                .cookieHandler(cookies).connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build()) {
            assertEquals(401, send(client, request("/api/products").GET().build()).statusCode());
            HttpResponse<String> initialCsrf = send(client, request("/api/auth/csrf").GET().build());
            assertEquals(200, initialCsrf.statusCode());
            String anonymousId = sessionCookie(cookies);
            assertTrue(cookies.getCookieStore().getCookies().stream()
                    .filter(cookie -> cookie.getName().equals("JSESSIONID"))
                    .allMatch(cookie -> cookie.isHttpOnly()));

            String form = "email=" + URLEncoder.encode(EMAIL, StandardCharsets.UTF_8)
                    + "&password=" + URLEncoder.encode(PASSWORD, StandardCharsets.UTF_8);
            HttpResponse<String> login = send(client, request("/api/auth/login")
                    .header("Content-Type", MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                    .header(JsonPath.read(initialCsrf.body(), "$.headerName"),
                            JsonPath.read(initialCsrf.body(), "$.token"))
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build());
            assertEquals(204, login.statusCode());
            String authenticatedId = sessionCookie(cookies);
            assertNotEquals(anonymousId, authenticatedId);
            assertEquals(200, send(client, request("/api/products").GET().build()).statusCode());

            HttpResponse<String> profile = send(client, request("/api/auth/me").GET().build());
            assertEquals(200, profile.statusCode());
            assertEquals(EMAIL, JsonPath.read(profile.body(), "$.email"));
            assertEquals("USER", JsonPath.read(profile.body(), "$.role"));
            int profileFieldCount = JsonPath.read(profile.body(), "$.length()");
            assertEquals(5, profileFieldCount);
            assertEquals("no-store", profile.headers().firstValue("Cache-Control").orElseThrow());

            HttpResponse<String> freshCsrf = send(client, request("/api/auth/csrf").GET().build());
            assertEquals(200, freshCsrf.statusCode());
            HttpResponse<String> logout = send(client, request("/api/auth/logout")
                    .header(JsonPath.read(freshCsrf.body(), "$.headerName"),
                            JsonPath.read(freshCsrf.body(), "$.token"))
                    .POST(HttpRequest.BodyPublishers.noBody()).build());
            assertEquals(204, logout.statusCode());
            assertTrue(logout.headers().allValues("Set-Cookie").stream()
                    .flatMap(value -> HttpCookie.parse(value).stream())
                    .anyMatch(cookie -> cookie.getName().equals("JSESSIONID") && cookie.getMaxAge() == 0),
                    "Logout must expire the session cookie: " + logout.headers().allValues("Set-Cookie"));
            assertEquals(401, send(client, request("/api/products").GET().build()).statusCode());

            assertEquals(401, send(client, request("/api/auth/me").GET().build()).statusCode());

            try (HttpClient replay = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
                assertEquals(401, send(replay, request("/api/products")
                        .header("Cookie", "JSESSIONID=" + authenticatedId).GET().build()).statusCode());
            }
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5));
    }

    private HttpResponse<String> send(HttpClient client, HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String sessionCookie(CookieManager cookies) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("JSESSIONID") && !cookie.hasExpired())
                .findFirst().orElseThrow().getValue();
    }

    private MockHttpSession loginSession() throws Exception {
        return (MockHttpSession) performLogin(fetchCsrf(null), EMAIL, PASSWORD)
                .andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }

    private ResultActions performLogin(SessionCsrf csrf, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .session(csrf.session())
                .with(request -> {
                    request.setRequestedSessionId(csrf.session().getId());
                    request.setRequestedSessionIdValid(true);
                    return request;
                })
                .header(csrf.headerName(), csrf.token())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("email", email)
                .param("password", password));
    }

    private SessionCsrf fetchCsrf(MockHttpSession session) throws Exception {
        var request = get("/api/auth/csrf");
        if (session != null) {
            request.session(session);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        MockHttpSession actualSession = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(actualSession);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new SessionCsrf(
                actualSession,
                JsonPath.read(body, "$.headerName"),
                JsonPath.read(body, "$.token")
        );
    }

    private record SessionCsrf(MockHttpSession session, String headerName, String token) {
    }
}
