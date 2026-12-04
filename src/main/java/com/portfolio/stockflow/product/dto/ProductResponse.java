package com.portfolio.stockflow.product.dto;

import com.portfolio.stockflow.product.domain.Product;

public record ProductResponse(
        Long id,
        String name,
        long price,
        int stockQuantity
) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getPrice(),
                product.getStockQuantity()
        );
    }
}