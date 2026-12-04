package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.ElasticsearchTestConfiguration;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {"stockflow.search.enabled=true", "stockflow.search.auto-sync.enabled=true",
        "stockflow.search.auto-sync.delay-ms=100", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Import({PostgresTestConfiguration.class, ElasticsearchTestConfiguration.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SearchOutboxSchedulingTest {
    @Autowired ProductService products;
    @Autowired ProductSearchService search;
    @Autowired SearchOutboxRepository outbox;

    @Test
    @Timeout(45)
    void scheduledWorkerProjectsCreateAndRenameWithoutAnExplicitSyncCall() throws Exception {
        var product = products.createProduct("자동첫이름 키보드", 1000, 10);
        await(() -> search.search("자동첫이름", 0, 10).totalElements() == 1 && outbox.count() == 0);
        products.updateProduct(product.getId(), "자동새이름 키보드", 2000);
        await(() -> search.search("자동새이름", 0, 10).totalElements() == 1
                && search.search("자동첫이름", 0, 10).totalElements() == 0 && outbox.count() == 0);
    }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(50);
        }
        assertTrue(condition.getAsBoolean(), "예약된 검색 반영 작업이 제한 시간 안에 완료되어야 합니다.");
    }
}
