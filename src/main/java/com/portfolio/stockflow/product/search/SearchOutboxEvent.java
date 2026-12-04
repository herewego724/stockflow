package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.domain.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "search_outbox", indexes = @Index(name = "idx_search_outbox_due", columnList = "next_attempt_at,id"))
public class SearchOutboxEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private long productId;
    @Column(nullable = false, length = 100)
    private String name;
    @Column(nullable = false)
    private long productVersion;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant nextAttemptAt;
    @Column(nullable = false)
    private int attempts;
    @Column(length = 50)
    private String lastError;

    protected SearchOutboxEvent() { }

    public SearchOutboxEvent(Product product) {
        var entry = SearchIndexEntry.from(product);
        productId = product.getId();
        name = product.getName();
        productVersion = entry.version();
        createdAt = Instant.now();
        nextAttemptAt = Instant.EPOCH;
    }

    public Long getId() { return id; }
    public long getProductId() { return productId; }
    public long getProductVersion() { return productVersion; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
    public SearchIndexEntry entry() {
        return new SearchIndexEntry(new ProductSearchDocument(productId, name), productVersion);
    }
}
