package com.portfolio.stockflow.product.service;

import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.exception.ProductNotFoundException;
import com.portfolio.stockflow.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest
@Import(ProductService.class)
class ProductServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void createsAndFindsProduct() {
        Product createdProduct = productService.createProduct(
                "무선 키보드",
                15000,
                10
        );

        assertNotNull(createdProduct.getId());

        entityManager.flush();
        entityManager.clear();

        Product foundProduct = productService.getProduct(
                createdProduct.getId()
        );

        assertEquals(createdProduct.getId(), foundProduct.getId());
        assertEquals("무선 키보드", foundProduct.getName());
        assertEquals(15000L, foundProduct.getPrice());
        assertEquals(10, foundProduct.getStockQuantity());
    }

    @Test
    void throwsWhenProductDoesNotExist() {
        assertThrows(
                ProductNotFoundException.class,
                () -> productService.getProduct(Long.MAX_VALUE)
        );
    }

    @Test
    void rejectsInvalidProductWithoutSaving() {
        long countBefore = productRepository.count();

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.createProduct("무선 키보드", -1, 10)
        );

        assertEquals(countBefore, productRepository.count());
    }
}