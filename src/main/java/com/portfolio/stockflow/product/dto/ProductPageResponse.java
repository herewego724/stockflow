package com.portfolio.stockflow.product.dto;

import com.portfolio.stockflow.product.domain.Product;
import org.springframework.data.domain.Page;

import java.util.List;

public record ProductPageResponse(
        List<ProductResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext
) {

    public static ProductPageResponse from(Page<Product> products) {
        return new ProductPageResponse(
                products.getContent().stream()
                        .map(ProductResponse::from)
                        .toList(),
                products.getNumber(),
                products.getSize(),
                products.getTotalElements(),
                products.getTotalPages(),
                products.hasNext()
        );
    }
}