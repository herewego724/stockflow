package com.portfolio.stockflow.dashboard;

import com.portfolio.stockflow.product.domain.StockMovementType;
import java.time.Instant;

public record DashboardMovement(long id, long productId, String productName, StockMovementType type,
        int quantity, int beforeQuantity, int afterQuantity, Instant createdAt) { }
