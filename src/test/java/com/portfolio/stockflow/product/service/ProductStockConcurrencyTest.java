package com.portfolio.stockflow.product.service;

import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.exception.InsufficientStockException;
import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import com.portfolio.stockflow.product.repository.StockMovementRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import(PostgresTestConfiguration.class)
class ProductStockConcurrencyTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Test
    void preventsOversellingWithConcurrentStockDecreases() throws Exception {
        int requestCount = 20;
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        try {
            for (int i = 0; i < requestCount; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();

                    if (!start.await(15, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("동시 시작 대기 시간을 초과했습니다.");
                    }

                    try {
                        productService.decreaseStock(product.getId(), 1);
                        return true;
                    } catch (InsufficientStockException exception) {
                        return false;
                    }
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            int successCount = 0;

            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    successCount++;
                }
            }

            assertEquals(10, successCount);
            assertEquals(10, requestCount - successCount);
            assertEquals(
                    0,
                    productService.getProduct(product.getId()).getStockQuantity()
            );
            assertEquals(
                    11L,
                    productService.getStockMovements(product.getId(), 0, 20)
                            .getTotalElements()
            );
        } finally {
            start.countDown();
            executor.shutdownNow();

            boolean terminated = executor.awaitTermination(10, TimeUnit.SECONDS);
            assertTrue(terminated, "테스트 작업이 종료되지 않았습니다.");

            stockMovementRepository.deleteByProduct_Id(product.getId());
            productRepository.deleteById(product.getId());
        }
    }
}