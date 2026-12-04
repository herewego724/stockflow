package com.portfolio.stockflow.product.search;

import co.elastic.clients.transport.rest5_client.low_level.Rest5ClientBuilder;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.core5.util.Timeout;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchProperties;
import org.springframework.boot.elasticsearch.autoconfigure.Rest5ClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class ProductSearchConfiguration {
    @Bean
    Clock searchOutboxClock() { return Clock.systemUTC(); }

    @Bean
    Rest5ClientBuilderCustomizer searchRequestTimeouts(ElasticsearchProperties properties) {
        return new Rest5ClientBuilderCustomizer() {
            @Override
            public void customize(Rest5ClientBuilder builder) { }

            @Override
            public void customize(RequestConfig.Builder builder) {
                // A connection timeout alone does not bound a server that accepts connections but stops responding.
                builder.setResponseTimeout(Timeout.ofMilliseconds(properties.getSocketTimeout().toMillis()));
                builder.setConnectionRequestTimeout(Timeout.ofMilliseconds(properties.getConnectionTimeout().toMillis()));
            }
        };
    }
}
