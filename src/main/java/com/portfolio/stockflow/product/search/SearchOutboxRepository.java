package com.portfolio.stockflow.product.search;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface SearchOutboxRepository extends JpaRepository<SearchOutboxEvent, Long> {
    List<SearchOutboxEvent> findTop100ByNextAttemptAtLessThanEqualOrderByIdAsc(Instant now);

    @Transactional
    @Modifying
    @Query("update SearchOutboxEvent e set e.attempts = e.attempts + 1, e.nextAttemptAt = :next, e.lastError = 'SEARCH_UNAVAILABLE' where e.id in :ids")
    int defer(@Param("ids") List<Long> ids, @Param("next") Instant next);
}
