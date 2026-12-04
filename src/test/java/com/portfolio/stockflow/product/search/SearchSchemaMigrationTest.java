package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {"stockflow.search.enabled=false", "spring.jpa.hibernate.ddl-auto=update"})
@Import(SearchSchemaMigrationTest.LegacyDatabase.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SearchSchemaMigrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class LegacyDatabase {
        @Bean
        @ServiceConnection
        PostgreSQLContainer legacyPostgres() {
            return new PostgreSQLContainer("postgres:17").withInitScript("search/legacy-products.sql");
        }
    }

    @Autowired ProductRepository products;
    @Autowired ProductService service;
    @Autowired SearchOutboxRepository outbox;

    @Test
    void addsVersionAndOutboxWithoutLosingAnExistingProduct() {
        var legacy = products.findById(1L).orElseThrow();
        assertEquals("기존 상품", legacy.getName());
        assertEquals(15000, legacy.getPrice());
        assertEquals(10, legacy.getStockQuantity());
        assertEquals(0, legacy.getVersion());
        service.updateProduct(1, "기존 상품 수정", 25000);
        var updated = products.findById(1L).orElseThrow();
        assertEquals(1, products.count());
        assertEquals(1, updated.getVersion());
        assertEquals(10, updated.getStockQuantity());
        assertEquals(25000, updated.getPrice());
        assertEquals(1, outbox.count());
        assertEquals(2, outbox.findAll().getFirst().getProductVersion());
    }
}
