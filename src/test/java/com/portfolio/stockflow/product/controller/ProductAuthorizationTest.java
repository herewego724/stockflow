package com.portfolio.stockflow.product.controller;

import com.portfolio.stockflow.member.dto.SignupRequest;
import com.portfolio.stockflow.member.service.MemberService;
import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.product.repository.StockMovementRepository;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
class ProductAuthorizationTest {

    private static final String USER_EMAIL = "authorization-user@example.com";
    private static final String ADMIN_EMAIL = "authorization-admin@example.com";
    private static final String PASSWORD = "StockFlow-authorization-2026!";
    private static final String CREATE_REQUEST = """
            {"name":"권한 테스트 상품","price":15000,"stockQuantity":10}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberService memberService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    private Product product;

    @BeforeEach
    void createTestFixtures() {
        memberService.signup(new SignupRequest(USER_EMAIL, PASSWORD, "일반 회원"));
        memberService.signup(new SignupRequest(ADMIN_EMAIL, PASSWORD, "관리자"));
        // Administrator provisioning is isolated to this rolled-back test transaction.
        assertEquals(1, jdbcTemplate.update(
                "update members set member_role = 'ADMIN' where email = ?", ADMIN_EMAIL));
        entityManager.clear();
        product = productService.createProduct("기존 상품", 1000, 10);
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void registeredRolesCanReadProductsAndHistory(String email) throws Exception {
        for (String path : readPaths()) {
            mockMvc.perform(get(path).with(httpBasic(email, PASSWORD)))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @MethodSource("writeRequests")
    void userCannotChangeProductsOrStock(WriteRequest action) throws Exception {
        mockMvc.perform(writeRequest(action)
                        .with(httpBasic(USER_EMAIL, PASSWORD)).with(csrf()))
                .andExpect(status().isForbidden());
        assertOriginalProductAndHistory();
    }

    @ParameterizedTest
    @MethodSource("writeRequests")
    void administratorCanChangeProductsAndStock(WriteRequest action) throws Exception {
        mockMvc.perform(writeRequest(action)
                        .with(httpBasic(ADMIN_EMAIL, PASSWORD)).with(csrf()))
                .andExpect(status().is(action.successStatus()));

        entityManager.flush();
        entityManager.clear();
        assertEquals(action.expectedStock(), productRepository.findById(product.getId())
                .orElseThrow().getStockQuantity());
        assertEquals(action.path().equals("/api/products") ? 2 : 1, productRepository.count());
        assertEquals(action.method().equals("PUT") ? 1 : 2, stockMovementRepository.count());
    }

    @Test
    void anonymousCannotReadProductsOrHistory() throws Exception {
        for (String path : readPaths()) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @ParameterizedTest
    @MethodSource("writeRequests")
    void anonymousCannotWriteEvenWithValidCsrf(WriteRequest action) throws Exception {
        mockMvc.perform(writeRequest(action).with(csrf()))
                .andExpect(status().isUnauthorized());
        assertOriginalProductAndHistory();
    }

    @ParameterizedTest
    @MethodSource("writeRequests")
    void administratorStillNeedsCsrfForEveryWrite(WriteRequest action) throws Exception {
        mockMvc.perform(writeRequest(action).with(httpBasic(ADMIN_EMAIL, PASSWORD)))
                .andExpect(status().isForbidden());
        assertOriginalProductAndHistory();
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void headUsesSameReadPermissionsAsGet(String email) throws Exception {
        for (String path : readPaths()) {
            mockMvc.perform(head(path).with(httpBasic(email, PASSWORD)))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {USER_EMAIL, ADMIN_EMAIL})
    void formLoginSessionPreservesDatabaseRole(String email) throws Exception {
        boolean admin = email.equals(ADMIN_EMAIL);
        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .with(csrf()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email).param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andExpect(authenticated().withUsername(email).withRoles(admin ? "ADMIN" : "USER"))
                .andReturn().getRequest().getSession(false);
        assertNotNull(session);

        mockMvc.perform(get("/api/products").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/products").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_REQUEST))
                .andExpect(status().is(admin ? 201 : 403));
        if (admin) {
            assertEquals(2, productRepository.count());
            assertEquals(2, stockMovementRepository.count());
        } else {
            assertOriginalProductAndHistory();
        }
    }

    @Test
    void signupAndClientRoleClaimsCannotGrantAdministratorAccess() throws Exception {
        String email = "authorization-claims@example.com";
        mockMvc.perform(post("/api/auth/signup").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"authorization-claims@example.com",
                                 "password":"StockFlow-authorization-2026!",
                                 "name":"권한 요청 회원","role":"ADMIN"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));

        mockMvc.perform(post("/api/products").with(httpBasic(email, PASSWORD)).with(csrf())
                        .header("X-Role", "ADMIN").param("role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"권한 요청 상품","price":15000,
                                 "stockQuantity":10,"role":"ADMIN"}
                                """))
                .andExpect(status().isForbidden());
        assertOriginalProductAndHistory();
    }

    private void assertOriginalProductAndHistory() {
        entityManager.flush();
        entityManager.clear();
        Product unchanged = productRepository.findById(product.getId()).orElseThrow();
        assertEquals("기존 상품", unchanged.getName());
        assertEquals(1000, unchanged.getPrice());
        assertEquals(10, unchanged.getStockQuantity());
        assertEquals(1, productRepository.count());
        assertEquals(1, stockMovementRepository.count());
    }

    private String[] readPaths() {
        return new String[]{"/api/products", "/api/products/" + product.getId(),
                "/api/products/" + product.getId() + "/stock/movements"};
    }

    private MockHttpServletRequestBuilder writeRequest(WriteRequest action) {
        return request(HttpMethod.valueOf(action.method()),
                action.path().replace("{id}", product.getId().toString()))
                .contentType(MediaType.APPLICATION_JSON).content(action.body());
    }

    private static Stream<Arguments> writeRequests() {
        return Stream.of(
                new WriteRequest("POST", "/api/products", CREATE_REQUEST, 201, 10),
                new WriteRequest("PUT", "/api/products/{id}",
                        "{\"name\":\"변경된 상품\",\"price\":2000}", 200, 10),
                new WriteRequest("POST", "/api/products/{id}/stock/increase",
                        "{\"quantity\":3}", 200, 13),
                new WriteRequest("POST", "/api/products/{id}/stock/decrease",
                        "{\"quantity\":4}", 200, 6)
        ).map(Arguments::of);
    }

    private record WriteRequest(String method, String path, String body,
                                int successStatus, int expectedStock) {
    }
}
