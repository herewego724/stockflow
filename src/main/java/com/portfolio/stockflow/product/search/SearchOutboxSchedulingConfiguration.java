package com.portfolio.stockflow.product.search;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "stockflow.search.enabled", havingValue = "true")
public class SearchOutboxSchedulingConfiguration {
    @Bean
    @ConditionalOnProperty(name = "stockflow.search.auto-sync.enabled", havingValue = "true", matchIfMissing = true)
    SearchOutboxScheduler searchOutboxScheduler(SearchOutboxProcessor processor) {
        return new SearchOutboxScheduler(processor);
    }

    static class SearchOutboxScheduler {
        private final SearchOutboxProcessor processor;
        SearchOutboxScheduler(SearchOutboxProcessor processor) { this.processor = processor; }

        @Scheduled(fixedDelayString = "${stockflow.search.auto-sync.delay-ms:1000}", initialDelayString = "${stockflow.search.auto-sync.delay-ms:1000}")
        public void run() { processor.processNextBatch(); }
    }
}
