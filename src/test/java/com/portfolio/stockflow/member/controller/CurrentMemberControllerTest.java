package com.portfolio.stockflow.member.controller;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.dto.MemberResponse;
import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.member.service.MemberService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class CurrentMemberControllerTest {

    private static final String USER_EMAIL = "current-user@example.com";
    private static final String ADMIN_EMAIL = "current-admin@example.com";
    private static final String PASSWORD = "StockFlow-current-2026!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberService memberService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MemberResponse user;
    private MemberResponse admin;

    @BeforeEach
    void createMembers() {
        user = memberService.signup(new SignupRequest(USER_EMAIL, PASSWORD, "일반 회원"));
        admin = MemberResponse.from(memberRepository.saveAndFlush(Member.createAdministrator(
                ADMIN_EMAIL, passwordEncoder.encode(PASSWORD), "관리자")));
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void returnsOnlyAuthenticatedMembersPublicFields(String email) throws Exception {
        expectMember(mockMvc.perform(get("/api/auth/me").with(httpBasic(email, PASSWORD))),
                email.equals(ADMIN_EMAIL) ? admin : user);
    }

    @Test
    void anonymousCannotReadMemberInformation() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void sessionLoginCanReadOwnMemberInformation(String email) throws Exception {
        MockHttpSession session = login(email);
        expectMember(mockMvc.perform(get("/api/auth/me").session(session)),
                email.equals(ADMIN_EMAIL) ? admin : user);
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void requestIdentityClaimsCannotSelectAnotherMember(String email) throws Exception {
        MemberResponse current = email.equals(ADMIN_EMAIL) ? admin : user;
        MemberResponse other = email.equals(ADMIN_EMAIL) ? user : admin;
        expectMember(mockMvc.perform(get("/api/auth/me").with(httpBasic(email, PASSWORD))
                        .param("id", other.id().toString())
                        .param("email", other.email())
                        .param("role", other.role().name())
                        .header("X-User-Id", other.id().toString())
                        .header("X-User-Email", other.email())), current);
    }

    @Test
    void returnsCanonicalIdentityAfterEmailNormalization() throws Exception {
        expectMember(mockMvc.perform(get("/api/auth/me")
                .with(httpBasic("  CURRENT-USER@EXAMPLE.COM  ", PASSWORD))), user);
    }

    @Test
    void sessionWithoutExistingMemberReturnsUnauthorizedInsteadOfServerError() throws Exception {
        MockHttpSession session = login(USER_EMAIL);
        memberRepository.deleteById(user.id());
        memberRepository.flush();

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("다시 로그인해 주세요."))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void logoutPreventsSubsequentMemberInformationLookup() throws Exception {
        MockHttpSession session = login(USER_EMAIL);
        expectMember(mockMvc.perform(get("/api/auth/me").session(session)), user);
        mockMvc.perform(post("/api/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpSession login(String email) throws Exception {
        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .with(csrf()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email).param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(email))
                .andReturn().getRequest().getSession(false);
        assertNotNull(session);
        return session;
    }

    private void expectMember(ResultActions response, MemberResponse expected) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.id").value(expected.id()))
                .andExpect(jsonPath("$.email").value(expected.email()))
                .andExpect(jsonPath("$.name").value(expected.name()))
                .andExpect(jsonPath("$.role").value(expected.role().name()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }
}
