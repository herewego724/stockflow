package com.portfolio.stockflow.product.repository;

import com.portfolio.stockflow.dashboard.DashboardMovement;
import com.portfolio.stockflow.product.domain.StockMovement;
import com.portfolio.stockflow.product.domain.StockMovementType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

public interface StockMovementRepository
        extends JpaRepository<StockMovement, Long>, JpaSpecificationExecutor<StockMovement> {

    @Query("select new com.portfolio.stockflow.dashboard.DashboardMovement(m.id, p.id, p.name, m.type, "
            + "m.quantity, m.beforeQuantity, m.afterQuantity, m.createdAt) "
            + "from StockMovement m join m.product p where m.type in :types order by m.id desc")
    List<DashboardMovement> findRecentForDashboard(@Param("types") Collection<StockMovementType> types, Pageable pageable);

    Page<StockMovement> findByProduct_Id(long productId, Pageable pageable);

    @Transactional
    void deleteByProduct_Id(long productId);
}
