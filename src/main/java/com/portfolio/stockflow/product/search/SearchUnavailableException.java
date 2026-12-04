package com.portfolio.stockflow.product.search;

public class SearchUnavailableException extends RuntimeException {
    public SearchUnavailableException() {
        super("상품 검색을 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    public SearchUnavailableException(Throwable cause) {
        super("상품 검색을 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.", cause);
    }
}
