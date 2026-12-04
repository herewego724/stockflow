package com.portfolio.stockflow.deployment;

import com.portfolio.stockflow.dashboard.DashboardService;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"stockflow.search.enabled=false", "STOCKFLOW_DB_PASSWORD=test-only",
        "STOCKFLOW_ELASTIC_PASSWORD=test-only"})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ProductionConfigurationTest {
    @Autowired Flyway flyway;
    @Autowired ProductService products;
    @Autowired DashboardService dashboard;
    @Autowired JdbcTemplate jdbc;
    @Autowired Environment environment;
    @Autowired MockMvc mvc;

    @Test
    void migratesAnEmptyDatabaseAndDoesNotReapplyOrLoseData() {
        var product = products.createProduct("배포 스키마 확인", 1000, 10);
        products.increaseStock(product.getId(), 2);
        flyway.validate();
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(12, products.getProduct(product.getId()).getStockQuantity());
        assertTrue(dashboard.getDashboard().recentMovements().stream()
                .anyMatch(movement -> movement.productId() == product.getId() && movement.afterQuantity() == 12));
        assertEquals(1, jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class));
    }

    @Test
    void enablesSchemaValidationAndSecureSessionSettings() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("true", environment.getProperty("spring.flyway.enabled"));
        assertEquals("false", environment.getProperty("spring.flyway.baseline-on-migrate"));
        assertEquals("true", environment.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("true", environment.getProperty("server.servlet.session.cookie.http-only"));
        assertEquals("lax", environment.getProperty("server.servlet.session.cookie.same-site"));
    }

    @Test
    void exposesMinimalReadinessWithoutAuthentication() throws Exception {
        mvc.perform(get("/api/ready")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(head("/api/ready")).andExpect(status().isOk());
    }

    @Test
    void doesNotExposeAuthenticatedDataOrAllowReadinessWrites() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ready").with(user("member").roles("USER")).with(csrf()))
                .andExpect(status().isMethodNotAllowed());
    }
}
