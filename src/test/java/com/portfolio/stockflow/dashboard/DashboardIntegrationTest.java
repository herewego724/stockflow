package com.portfolio.stockflow.dashboard;

import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.product.repository.StockMovementRepository;
import com.portfolio.stockflow.product.search.SearchOutboxRepository;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"stockflow.search.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@WithMockUser(roles = "USER")
class DashboardIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ProductService products;
    @Autowired ProductRepository repository;
    @Autowired StockMovementRepository movements;
    @Autowired SearchOutboxRepository outbox;
    @Autowired DashboardService dashboard;

    @BeforeEach
    void clearFixtures() {
        outbox.deleteAll();
        movements.deleteAll();
        repository.deleteAll();
    }

    @Test
    void returnsZeroSummaryAndEmptyRecentActivity() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.metrics.totalProducts").value(0))
                .andExpect(jsonPath("$.metrics.outOfStockProducts").value(0))
                .andExpect(jsonPath("$.metrics.totalStockQuantity").value(0))
                .andExpect(jsonPath("$.recentMovements").isEmpty())
                .andExpect(jsonPath("$.generatedAt").isNotEmpty());
    }

    @Test
    void summarizesCurrentStockAndExcludesInitialMovements() throws Exception {
        var keyboard = products.createProduct("무선 키보드", 69000, 10);
        products.createProduct("품절 상품", 1000, 0);
        var mouse = products.createProduct("마우스", 29000, 5);
        products.increaseStock(keyboard.getId(), 3);
        products.decreaseStock(mouse.getId(), 5);
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.totalProducts").value(3))
                .andExpect(jsonPath("$.metrics.outOfStockProducts").value(2))
                .andExpect(jsonPath("$.metrics.totalStockQuantity").value(13))
                .andExpect(jsonPath("$.recentMovements.length()").value(2))
                .andExpect(jsonPath("$.recentMovements[0].productId").value(mouse.getId()))
                .andExpect(jsonPath("$.recentMovements[0].productName").value("마우스"))
                .andExpect(jsonPath("$.recentMovements[0].type").value("DECREASE"))
                .andExpect(jsonPath("$.recentMovements[0].beforeQuantity").value(5))
                .andExpect(jsonPath("$.recentMovements[0].afterQuantity").value(0))
                .andExpect(jsonPath("$.recentMovements[1].type").value("INCREASE"))
                .andExpect(jsonPath("$.recentMovements[1].quantity").value(3));
    }

    @Test
    void usesLongForTheSumOfIntegerStockQuantities() throws Exception {
        products.createProduct("큰 재고 A", 1000, Integer.MAX_VALUE);
        products.createProduct("큰 재고 B", 2000, Integer.MAX_VALUE);
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.totalStockQuantity").value(4294967294L))
                .andExpect(jsonPath("$.recentMovements").isEmpty());
    }

    @Test
    void limitsRecentActivityToTheLatestTenSnapshots() throws Exception {
        var product = products.createProduct("반복 입고 상품", 1000, 10);
        for (int i = 0; i < 12; i++) products.increaseStock(product.getId(), 1);
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recentMovements.length()").value(10))
                .andExpect(jsonPath("$.recentMovements[0].beforeQuantity").value(21))
                .andExpect(jsonPath("$.recentMovements[0].afterQuantity").value(22))
                .andExpect(jsonPath("$.recentMovements[9].afterQuantity").value(13));
    }

    @Test
    void displaysTheCurrentProductNameWithoutChangingSnapshots() throws Exception {
        var product = products.createProduct("이전 이름", 1000, 10);
        products.increaseStock(product.getId(), 2);
        products.updateProduct(product.getId(), "<현재 이름> & 상품", 2000);
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.recentMovements[0].productName").value("<현재 이름> & 상품"))
                .andExpect(jsonPath("$.recentMovements[0].beforeQuantity").value(10))
                .andExpect(jsonPath("$.recentMovements[0].afterQuantity").value(12));
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ADMIN"})
    void allowsMembersToReadWithoutCsrf(String role) throws Exception {
        mvc.perform(get("/api/dashboard").with(user("reader").roles(role))).andExpect(status().isOk());
        mvc.perform(head("/api/dashboard").with(user("reader").roles(role))).andExpect(status().isOk());
    }

    @Test
    @WithAnonymousUser
    void rejectsAnonymousAccess() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(head("/api/dashboard")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void rejectsUnsupportedRoles() throws Exception {
        mvc.perform(get("/api/dashboard")).andExpect(status().isForbidden());
    }

    @Test
    void doesNotAllowWritesToTheDashboardEndpoint() throws Exception {
        mvc.perform(post("/api/dashboard").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void remainsAvailableWhenSearchIsDisabled() throws Exception {
        products.createProduct("검색과 독립적인 상품", 1000, 4);
        mvc.perform(get("/api/products/search").param("query", "상품")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/dashboard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.totalStockQuantity").value(4));
    }

    @Test
    @Timeout(45)
    void keepsSummaryAndLatestMovementInOneSnapshotDuringConcurrentWrites() throws Exception {
        var product = products.createProduct("동시 집계 상품", 1000, 10);
        products.increaseStock(product.getId(), 1);
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var writer = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("동시 시작 대기 초과");
                for (int i = 0; i < 40; i++) products.increaseStock(product.getId(), 1);
                return null;
            });
            var reader = executor.submit(() -> {
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("동시 시작 대기 초과");
                for (int i = 0; i < 30; i++) {
                    var result = dashboard.getDashboard();
                    assertEquals(1, result.metrics().totalProducts());
                    assertEquals(result.metrics().totalStockQuantity(), result.recentMovements().getFirst().afterQuantity());
                }
                return null;
            });
            start.countDown();
            writer.get(30, TimeUnit.SECONDS);
            reader.get(30, TimeUnit.SECONDS);
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }
}
