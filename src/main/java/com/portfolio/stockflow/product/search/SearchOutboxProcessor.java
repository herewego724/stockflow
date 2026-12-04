package com.portfolio.stockflow.product.search;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class SearchOutboxProcessor {
    private static final Logger log = LoggerFactory.getLogger(SearchOutboxProcessor.class);
    private final SearchOutboxRepository outbox;
    private final ObjectProvider<ProductSearchIndex> indexes;
    private final Clock clock;
    private final long retryDelayMillis;
    private final AtomicBoolean running = new AtomicBoolean();

    public SearchOutboxProcessor(SearchOutboxRepository outbox, ObjectProvider<ProductSearchIndex> indexes,
            Clock clock, @Value("${stockflow.search.auto-sync.retry-delay-ms:5000}") long retryDelayMillis) {
        if (retryDelayMillis < 1) throw new IllegalArgumentException("검색 재시도 간격은 1ms 이상이어야 합니다.");
        this.outbox = outbox;
        this.indexes = indexes;
        this.clock = clock;
        this.retryDelayMillis = retryDelayMillis;
    }

    public BatchResult processNextBatch() {
        if (!running.compareAndSet(false, true)) return new BatchResult(0, 0);
        try {
            var index = indexes.getIfAvailable();
            if (index == null) return new BatchResult(0, 0);
            var events = outbox.findTop100ByNextAttemptAtLessThanEqualOrderByIdAsc(clock.instant());
            if (events.isEmpty()) return new BatchResult(0, 0);
            var ids = events.stream().map(SearchOutboxEvent::getId).toList();
            var latest = new LinkedHashMap<Long, SearchIndexEntry>();
            for (var event : events) latest.merge(event.getProductId(), event.entry(),
                    (old, incoming) -> incoming.version() > old.version() ? incoming : old);
            try {
                // These HTTP requests run outside the product transaction and do not hold its row lock.
                index.upsert(latest.values().stream().toList());
                index.refresh();
            } catch (SearchUnavailableException exception) {
                Instant next = clock.instant().plusMillis(retryDelayMillis);
                outbox.defer(ids, next);
                log.warn("검색 자동 반영 실패: {}건을 {} 이후 재시도합니다.", ids.size(), next);
                return new BatchResult(0, ids.size());
            }
            // If this acknowledgement fails, the same immutable versions can be replayed safely.
            outbox.deleteAllByIdInBatch(ids);
            return new BatchResult(ids.size(), 0);
        } finally { running.set(false); }
    }

    public record BatchResult(int acknowledged, int deferred) { }
}
