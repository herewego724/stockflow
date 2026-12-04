package com.portfolio.stockflow.member.bootstrap;

import com.portfolio.stockflow.member.domain.Member;
import com.portfolio.stockflow.member.domain.MemberRole;
import com.portfolio.stockflow.member.repository.MemberRepository;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "stockflow.bootstrap.admin.enabled=true",
        "stockflow.bootstrap.admin.email=initial-admin@example.com",
        "stockflow.bootstrap.admin.password=StockFlow-initial-2026!",
        "stockflow.bootstrap.admin.name=초기 관리자"
})
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@DirtiesContext
@Transactional
class AdminBootstrapIntegrationTest {

    private static final String EMAIL = "initial-admin@example.com";
    private static final String PASSWORD = "StockFlow-initial-2026!";

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AdminBootstrap bootstrap;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void startupCreatesUsableAdministratorAndReexecutionPreservesAccount() throws Exception {
        Member original = memberRepository.findByEmail(EMAIL).orElseThrow();
        Long id = original.getId();
        String hash = original.getPasswordHash();
        assertEquals(MemberRole.ADMIN, original.getRole());
        assertNotEquals(PASSWORD, hash);
        assertTrue(passwordEncoder.matches(PASSWORD, hash));

        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .with(csrf()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", EMAIL).param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(EMAIL).withRoles("ADMIN"))
                .andReturn().getRequest().getSession(false);
        assertNotNull(session);
        mockMvc.perform(post("/api/products").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"초기 관리자 등록 상품","price":1000,"stockQuantity":10}
                                """))
                .andExpect(status().isCreated());

        bootstrap.run(new DefaultApplicationArguments());
        bootstrap.run(new DefaultApplicationArguments());
        Member unchanged = memberRepository.findByEmail(EMAIL).orElseThrow();
        assertEquals(1, memberRepository.count());
        assertEquals(id, unchanged.getId());
        assertEquals(hash, unchanged.getPasswordHash());
        assertEquals(MemberRole.ADMIN, unchanged.getRole());
    }
}
