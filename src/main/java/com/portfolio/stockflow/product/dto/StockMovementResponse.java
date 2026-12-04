package com.portfolio.stockflow.product.dto;

import com.portfolio.stockflow.product.domain.StockMovement;
import com.portfolio.stockflow.product.domain.StockMovementType;

import java.time.Instant;

public record StockMovementResponse(
        Long id,
        StockMovementType type,
        int quantity,
        int beforeQuantity,
        int afterQuantity,
        Instant createdAt
) {

    public static StockMovementResponse from(StockMovement movement) {
        return new StockMovementResponse(
                movement.getId(),
                movement.getType(),
                movement.getQuantity(),
                movement.getBeforeQuantity(),
                movement.getAfterQuantity(),
                movement.getCreatedAt()
        );
    }
}