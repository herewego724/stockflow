package com.portfolio.stockflow.member.controller;

import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.member.service.MemberService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class MemberAuthenticationTest {

    private static final String EMAIL = "auth@example.com";
    private static final String PASSWORD = "StockFlow-auth-2026!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberService memberService;

    @Autowired
    private MemberRepository memberRepository;

    @BeforeEach
    void createTestMember() {
        memberService.signup(new SignupRequest(EMAIL, PASSWORD, "인증 테스터"));
    }

    @AfterEach
    void cleanTestMember() {
        memberRepository.findByEmail(EMAIL).ifPresent(memberRepository::delete);
    }

    @Test
    void authenticatesRegisteredMemberUsingStoredPasswordHash() throws Exception {
        mockMvc.perform(get("/api/products").with(httpBasic(EMAIL, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(EMAIL).withRoles("USER"))
                .andExpect(jsonPath("$.content").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"AUTH@EXAMPLE.COM", "  auth@example.com  ", "\tauth@example.com\t"})
    void normalizesEmailBeforeAuthentication(String email) throws Exception {
        mockMvc.perform(get("/api/products").with(httpBasic(email, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername(EMAIL).withRoles("USER"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-password", "", " StockFlow-auth-2026!", "StockFlow-auth-2026! "})
    void rejectsIncorrectPasswordWithoutTrimmingIt(String password) throws Exception {
        mockMvc.perform(get("/api/products").with(httpBasic(EMAIL, password)))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing@example.com", "", " ", "not-an-email"})
    void rejectsUnknownOrBlankEmail(String email) throws Exception {
        mockMvc.perform(get("/api/products").with(httpBasic(email, PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @Test
    void rejectsOversizedUnknownEmailAsAuthenticationFailure() throws Exception {
        mockMvc.perform(get("/api/products").with(httpBasic("a".repeat(300) + "@example.com", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    @ParameterizedTest
    @MethodSource("malformedBasicHeaders")
    void rejectsMalformedBasicHeaders(String header) throws Exception {
        mockMvc.perform(get("/api/products").header("Authorization", header))
                .andExpect(status().isUnauthorized())
                .andExpect(unauthenticated());
    }

    static Stream<String> malformedBasicHeaders() {
        return Stream.of(
                "Basic !!!",
                "Basic " + Base64.getEncoder().encodeToString("no-colon".getBytes(StandardCharsets.UTF_8))
        );
    }

    @Test
    void repeatedAuthenticationDoesNotEraseStoredPasswordHash() throws Exception {
        String originalHash = memberRepository.findByEmail(EMAIL).orElseThrow().getPasswordHash();

        for (int request = 0; request < 2; request++) {
            mockMvc.perform(get("/api/products").with(httpBasic(EMAIL, PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(authenticated().withUsername(EMAIL));
        }

        assertEquals(originalHash, memberRepository.findByEmail(EMAIL).orElseThrow().getPasswordHash());
    }

    @Test
    void rejectsPasswordSuffixBeyondBcryptByteLimit() throws Exception {
        String boundaryEmail = "auth-boundary@example.com";
        String boundaryPassword = "가".repeat(24);
        memberService.signup(new SignupRequest(boundaryEmail, boundaryPassword, "경계값 테스터"));

        try {
            mockMvc.perform(get("/api/products")
                            .header("Authorization", basicHeader(boundaryEmail, boundaryPassword)))
                    .andExpect(status().isOk())
                    .andExpect(authenticated().withUsername(boundaryEmail));

            mockMvc.perform(get("/api/products")
                            .header("Authorization", basicHeader(boundaryEmail, boundaryPassword + "x")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(unauthenticated());
        } finally {
            memberRepository.findByEmail(boundaryEmail).ifPresent(memberRepository::delete);
        }
    }

    private static String basicHeader(String email, String password) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (email + ":" + password).getBytes(StandardCharsets.UTF_8)
        );
    }
}
