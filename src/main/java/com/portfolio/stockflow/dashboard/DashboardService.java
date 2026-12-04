package com.portfolio.stockflow.dashboard;

import com.portfolio.stockflow.product.domain.StockMovementType;
import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.product.repository.StockMovementRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class DashboardService {
    private final ProductRepository products;
    private final StockMovementRepository movements;

    public DashboardService(ProductRepository products, StockMovementRepository movements) {
        this.products = products;
        this.movements = movements;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardResponse getDashboard() {
        var metrics = products.summarizeForDashboard();
        var recent = movements.findRecentForDashboard(
                List.of(StockMovementType.INCREASE, StockMovementType.DECREASE), PageRequest.of(0, 10));
        return new DashboardResponse(metrics, recent, Instant.now());
    }
}
