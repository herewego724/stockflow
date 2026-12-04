package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.domain.Product;

public record SearchIndexEntry(ProductSearchDocument document, long version) {
    public static SearchIndexEntry from(Product product) {
        return new SearchIndexEntry(ProductSearchDocument.from(product), Math.addExact(product.getVersion(), 1));
    }
}
