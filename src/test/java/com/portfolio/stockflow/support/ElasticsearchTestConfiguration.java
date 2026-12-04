package com.portfolio.stockflow.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
public class ElasticsearchTestConfiguration {
    public static final String PASSWORD = "StockFlow-search-test-2026!";

    @Bean(initMethod = "start", destroyMethod = "stop")
    GenericContainer<?> searchContainer() {
        return new GenericContainer<>(DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:9.4.8"))
                .withEnv("discovery.type", "single-node")
                .withEnv("xpack.security.enabled", "true")
                .withEnv("xpack.security.http.ssl.enabled", "false")
                .withEnv("ELASTIC_PASSWORD", PASSWORD)
                .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
                .withExposedPorts(9200)
                .waitingFor(Wait.forHttp("/").withBasicCredentials("elastic", PASSWORD).forStatusCode(200)
                        .withStartupTimeout(Duration.ofMinutes(2)));
    }

    @Bean
    DynamicPropertyRegistrar searchProperties(GenericContainer<?> searchContainer) {
        return registry -> {
            registry.add("spring.elasticsearch.uris", () -> "http://" + searchContainer.getHost() + ":" + searchContainer.getMappedPort(9200));
            registry.add("spring.elasticsearch.username", () -> "elastic");
            registry.add("spring.elasticsearch.password", () -> PASSWORD);
            registry.add("spring.elasticsearch.connection-timeout", () -> "1s");
            registry.add("spring.elasticsearch.socket-timeout", () -> "5s");
        };
    }
}
