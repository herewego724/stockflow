package com.portfolio.stockflow.product.repository;

import com.portfolio.stockflow.dashboard.DashboardMetrics;
import com.portfolio.stockflow.product.domain.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Page<Product> findByStockQuantity(int stockQuantity, Pageable pageable);

    Page<Product> findByStockQuantityLessThanEqual(int stockQuantity, Pageable pageable);

    @Query("select new com.portfolio.stockflow.dashboard.DashboardMetrics(count(p), "
            + "coalesce(sum(case when p.stockQuantity = 0 then 1L else 0L end), 0L), "
            + "coalesce(sum(p.stockQuantity), 0L)) from Product p")
    DashboardMetrics summarizeForDashboard();

    Optional<Product> findTopByOrderByIdDesc();

    List<Product> findByIdGreaterThanAndIdLessThanEqualOrderByIdAsc(long afterId, long upperId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :productId")
    Optional<Product> findByIdForUpdate(@Param("productId") long productId);
}
