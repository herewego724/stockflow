package com.portfolio.stockflow.member.controller;

import com.jayway.jsonpath.JsonPath;
import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.domain.MemberRole;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class SignupControllerTest {

    private static final String EMAIL = "signup@example.com";
    private static final String PASSWORD = "StockFlow-test-2026!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @AfterEach
    void cleanTestMembers() {
        memberRepository.deleteAll();
    }

    @Test
    void signsUpWithNormalizedIdentityAndHashedPassword() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("  SIGNUP@EXAMPLE.COM  ", PASSWORD, "  테스터  ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.name").value("테스터"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        Member stored = memberRepository.findByEmail(EMAIL).orElseThrow();
        assertEquals(1L, memberRepository.count());
        assertEquals(MemberRole.USER, stored.getRole());
        assertNotEquals(PASSWORD, stored.getPasswordHash());
        assertTrue(passwordEncoder.matches(PASSWORD, stored.getPasswordHash()));
        assertFalse(passwordEncoder.matches("wrong-password", stored.getPasswordHash()));
    }

    @Test
    void rejectsDuplicateEmailWithoutReplacingOriginalPassword() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(EMAIL, PASSWORD, "첫 회원")))
                .andExpect(status().isCreated());

        String otherPassword = "Another-test-passphrase-2026!";
        mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(" SIGNUP@EXAMPLE.COM ", otherPassword, "두 번째 회원")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        Member stored = memberRepository.findByEmail(EMAIL).orElseThrow();
        assertEquals(1L, memberRepository.count());
        assertEquals("첫 회원", stored.getName());
        assertTrue(passwordEncoder.matches(PASSWORD, stored.getPasswordHash()));
        assertFalse(passwordEncoder.matches(otherPassword, stored.getPasswordHash()));
    }

    @Test
    void clientCannotChooseAdministratorRole() throws Exception {
        String request = """
                {
                    "email": "signup@example.com",
                    "password": "StockFlow-test-2026!",
                    "name": "테스터",
                    "role": "ADMIN"
                }
                """;

        mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));

        assertEquals(MemberRole.USER, memberRepository.findByEmail(EMAIL).orElseThrow().getRole());
    }

    @Test
    void issuesUsableCsrfTokenForAnonymousSignup() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.headerName").isNotEmpty())
                .andReturn();

        String cacheControl = csrfResult.getResponse().getHeader("Cache-Control");
        assertNotNull(cacheControl);
        assertTrue(cacheControl.contains("no-store"));

        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        assertNotNull(session);
        String body = csrfResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String headerName = JsonPath.read(body, "$.headerName");
        String token = JsonPath.read(body, "$.token");

        mockMvc.perform(post("/api/auth/signup")
                        .session(session)
                        .header(headerName, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(EMAIL, PASSWORD, "테스터")))
                .andExpect(status().isCreated());
    }

    @Test
    void rejectsSignupWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(EMAIL, PASSWORD, "테스터")))
                .andExpect(status().isForbidden());

        assertEquals(0L, memberRepository.count());
    }

    @Test
    void signupDoesNotAuthenticateProtectedRequests() throws Exception {
        MvcResult signupResult = mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(EMAIL, PASSWORD, "테스터")))
                .andExpect(status().isCreated())
                .andReturn();

        var protectedRequest = get("/api/products");
        MockHttpSession session = (MockHttpSession) signupResult.getRequest().getSession(false);
        if (session != null) {
            protectedRequest.session(session);
        }
        mockMvc.perform(protectedRequest).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsInvalidSignupWithoutSavingMember(String request) throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertEquals(0L, memberRepository.count());
    }

    static Stream<String> invalidRequests() {
        return Stream.of(
                """
                {"password":"StockFlow-test-2026!","name":"테스터"}
                """,
                request("not-an-email", PASSWORD, "테스터"),
                """
                {"email":"signup@example.com","name":"테스터"}
                """,
                request(EMAIL, "short", "테스터"),
                request(EMAIL, "a".repeat(65), "테스터"),
                request(EMAIL, "가".repeat(25), "테스터"),
                request(EMAIL, PASSWORD, " "),
                request(EMAIL, PASSWORD, "가".repeat(51)),
                """
                {"email":"signup@example.com","password":"StockFlow-test-2026!"}
                """,
                "{"
        );
    }

    private static String request(String email, String password, String name) {
        return """
                {"email":"%s","password":"%s","name":"%s"}
                """.formatted(email, password, name);
    }
}
