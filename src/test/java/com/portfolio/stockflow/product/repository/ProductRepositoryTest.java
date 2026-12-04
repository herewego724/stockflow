package com.portfolio.stockflow.product.repository;

import com.portfolio.stockflow.product.domain.Product;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DataJpaTest
class ProductRepositoryTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void savesAndFindsProduct() {
        Product product = new Product("무선 키보드", 15000, 10);

        Product savedProduct = productRepository.saveAndFlush(product);

        assertNotNull(savedProduct.getId());

        entityManager.clear();

        Product foundProduct = productRepository
                .findById(savedProduct.getId())
                .orElseThrow();

        assertEquals(savedProduct.getId(), foundProduct.getId());
        assertEquals("무선 키보드", foundProduct.getName());
        assertEquals(15000L, foundProduct.getPrice());
        assertEquals(10, foundProduct.getStockQuantity());
    }
}