package com.portfolio.stockflow.product.exception;

public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(long productId) {
        super("상품을 찾을 수 없습니다. 상품 번호: " + productId);
    }
}