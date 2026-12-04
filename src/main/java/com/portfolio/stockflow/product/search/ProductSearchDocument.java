package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.domain.Product;

public record ProductSearchDocument(long id, String name) {
    public static ProductSearchDocument from(Product product) {
        return new ProductSearchDocument(product.getId(), product.getName());
    }
}
