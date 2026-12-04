package com.portfolio.stockflow.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record StockChangeRequest(

        @NotNull(message = "입출고 수량은 필수입니다.")
        @Positive(message = "입출고 수량은 1 이상이어야 합니다.")
        Integer quantity

) {
}