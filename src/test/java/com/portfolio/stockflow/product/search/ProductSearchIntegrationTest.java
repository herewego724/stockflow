package com.portfolio.stockflow.product.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.repository.ProductRepository;
import com.portfolio.stockflow.product.repository.StockMovementRepository;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.ElasticsearchTestConfiguration;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import java.util.stream.IntStream;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@SpringBootTest(properties = {"stockflow.search.enabled=true", "stockflow.search.auto-sync.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@AutoConfigureMockMvc
@Import({PostgresTestConfiguration.class, ElasticsearchTestConfiguration.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@WithMockUser(roles = "ADMIN")
class ProductSearchIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ElasticsearchClient client;
    @Autowired GenericContainer<?> searchContainer;
    @Autowired ProductService products;
    @Autowired ProductRepository repository;
    @Autowired StockMovementRepository movements;
    @Autowired SearchOutboxRepository outbox;
    @Autowired ObjectProvider<ProductSearchIndex> indexes;
    @Autowired PlatformTransactionManager transactionManager;

    private SearchOutboxProcessor processorAt(Instant now) {
        return new SearchOutboxProcessor(outbox, indexes, Clock.fixed(now, ZoneOffset.UTC), 5000);
    }

    @BeforeEach
    void clearFixtures() throws Exception {
        outbox.deleteAll();
        movements.deleteAll();
        repository.deleteAll();
        if (client.indices().exists(e -> e.index(ProductSearchIndex.INDEX)).value()) {
            client.indices().delete(d -> d.index(ProductSearchIndex.INDEX));
        }
    }

    @Test
    void searchesKoreanPrefixesWithStablePagination() throws Exception {
        var first = products.createProduct("무선 키보드", Long.MAX_VALUE, 10);
        var second = products.createProduct("기계식 키보드", 79000, 5);
        products.createProduct("모니터", 250000, 2);
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.indexedCount").value(3));
        mvc.perform(get("/api/products/search").param("query", "키보").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(second.getId()))
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(get("/api/products/search").param("query", " 키보 ").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(first.getId()))
                .andExpect(jsonPath("$.content[0].price").value(Long.MAX_VALUE))
                .andExpect(jsonPath("$.hasNext").value(false));
        mvc.perform(get("/api/products/search").param("query", "키보").param("page", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void matchesAllWordsIgnoringEnglishCaseWithoutQuerySyntax() throws Exception {
        products.createProduct("Wireless Keyboard", 1000, 1);
        products.createProduct("Wired Keyboard", 2000, 2);
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/products/search").param("query", "WIRELESS key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Wireless Keyboard"));
        mvc.perform(get("/api/products/search").param("query", "*"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void readsLatestValuesFromDatabaseAndRefreshesRenamedProductsOnSync() throws Exception {
        var product = products.createProduct("무선 키보드", 1000, 10);
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk());
        products.updateProduct(product.getId(), "새이름 마우스", Long.MAX_VALUE);
        products.increaseStock(product.getId(), 3);
        mvc.perform(get("/api/products/search").param("query", "무선"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].name").value("새이름 마우스"))
                .andExpect(jsonPath("$.content[0].price").value(Long.MAX_VALUE))
                .andExpect(jsonPath("$.content[0].stockQuantity").value(13));
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.indexedCount").value(1));
        mvc.perform(get("/api/products/search").param("query", "무선"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/products/search").param("query", "새이름"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].stockQuantity").value(13));
    }

    @Test
    void syncsAcrossBatchBoundaryWithoutDuplicatingDocuments() throws Exception {
        repository.saveAll(IntStream.rangeClosed(1, 201).mapToObj(n -> new Product("일괄 상품 " + n, n, n)).toList());
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.indexedCount").value(201));
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/products/search").param("query", "일괄").param("page", "2").param("size", "100"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(201))
                .andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.content[0].name").value("일괄 상품 1"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void allowsUsersToSearchAnEmptyIndex() throws Exception {
        mvc.perform(get("/api/products/search").param("query", "없는상품"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void syncsAnEmptyDatabase() throws Exception {
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.indexedCount").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void rejectsBlankQueries(String query) throws Exception {
        mvc.perform(get("/api/products/search").param("query", query)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMissingOrOverlongQueries() throws Exception {
        mvc.perform(get("/api/products/search")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/products/search").param("query", "가".repeat(101))).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"-1,10", "0,0", "0,101", "1000,10", "2147483647,100"})
    void rejectsInvalidOrExcessiveSearchWindows(String page, String size) throws Exception {
        mvc.perform(get("/api/products/search").param("query", "상품").param("page", page).param("size", size))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithAnonymousUser
    void rejectsAnonymousSearch() throws Exception {
        mvc.perform(get("/api/products/search").param("query", "상품")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void rejectsSyncByOrdinaryUsers() throws Exception {
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void requiresCsrfForSync() throws Exception {
        mvc.perform(post("/api/products/search/sync")).andExpect(status().isForbidden());
    }

    @Test
    @Timeout(30)
    void returns503DuringSearchOutageWhileProductOperationsStillWork() throws Exception {
        var product = products.createProduct("장애 검증 상품", 1000, 10);
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk());
        var docker = searchContainer.getDockerClient();
        docker.pauseContainerCmd(searchContainer.getContainerId()).exec();
        try {
            mvc.perform(get("/api/products/search").param("query", "검증"))
                    .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.detail").value("상품 검색을 사용할 수 없습니다. 잠시 후 다시 시도해 주세요."));
            mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isServiceUnavailable());
            mvc.perform(get("/api/products/{id}", product.getId())).andExpect(status().isOk());
            mvc.perform(post("/api/products/{id}/stock/increase", product.getId()).with(csrf())
                            .contentType("application/json").content("{\"quantity\":1}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.stockQuantity").value(11));
        } finally { docker.unpauseContainerCmd(searchContainer.getContainerId()).exec(); }
        mvc.perform(get("/api/products/search").param("query", "검증"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].stockQuantity").value(11));
    }

    @Test
    void automaticallyProjectsCommittedCreatesAndRenames() throws Exception {
        var product = products.createProduct("첫이름 키보드", 1000, 10);
        assertEquals(1, outbox.count());
        assertEquals(1, processorAt(Instant.now()).processNextBatch().acknowledged());
        mvc.perform(get("/api/products/search").param("query", "첫이름"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        products.updateProduct(product.getId(), "새이름 키보드", 2000);
        assertEquals(1, processorAt(Instant.now()).processNextBatch().acknowledged());
        assertEquals(0, outbox.count());
        mvc.perform(get("/api/products/search").param("query", "첫이름"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/products/search").param("query", "새이름"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].price").value(2000));
        assertEquals(products.getProduct(product.getId()).getVersion() + 1,
                client.get(g -> g.index(ProductSearchIndex.INDEX).id(product.getId().toString()), ProductSearchDocument.class).version());
    }

    @Test
    void rollsBackTheProductHistoryAndSearchEventTogether() {
        var transaction = new TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            var product = products.createProduct("취소될 상품", 1000, 10);
            products.updateProduct(product.getId(), "취소될 수정", 2000);
            throw new IllegalStateException("검증을 위한 트랜잭션 취소");
        }));
        assertEquals(0, repository.count());
        assertEquals(0, movements.count());
        assertEquals(0, outbox.count());
    }

    @Test
    void doesNotQueueFailedValidationOrStockOnlyChanges() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> products.createProduct("상품", -1, 1));
        assertEquals(0, outbox.count());
        var product = products.createProduct("재고 확인 상품", 1000, 10);
        processorAt(Instant.now()).processNextBatch();
        assertThrows(IllegalArgumentException.class, () -> products.updateProduct(product.getId(), " ", 2000));
        products.increaseStock(product.getId(), 2);
        products.decreaseStock(product.getId(), 1);
        assertEquals(0, outbox.count());
        mvc.perform(get("/api/products/search").param("query", "재고 확인"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].stockQuantity").value(11));
    }

    @Test
    @Timeout(30)
    void keepsWritesSuccessfulDuringOutageAndRecoversWithANewProcessor() throws Exception {
        var docker = searchContainer.getDockerClient();
        docker.pauseContainerCmd(searchContainer.getContainerId()).exec();
        Instant now = Instant.now();
        try {
            assertTimeout(Duration.ofSeconds(3), () -> mvc.perform(post("/api/products").with(csrf())
                            .contentType("application/json").content("{\"name\":\"장애중등록\",\"price\":1000,\"stockQuantity\":10}"))
                    .andExpect(status().isCreated()));
            var product = repository.findTopByOrderByIdDesc().orElseThrow();
            assertTimeout(Duration.ofSeconds(3), () -> mvc.perform(put("/api/products/{id}", product.getId()).with(csrf())
                            .contentType("application/json").content("{\"name\":\"복구용새이름\",\"price\":2000}"))
                    .andExpect(status().isOk()));
            var failed = processorAt(now).processNextBatch();
            assertEquals(2, failed.deferred());
            assertEquals(2, outbox.count());
            for (var event : outbox.findAll()) {
                assertEquals(1, event.getAttempts());
                assertEquals("SEARCH_UNAVAILABLE", event.getLastError());
                assertTrue(event.getNextAttemptAt().isAfter(now));
            }
            assertEquals(0, processorAt(now).processNextBatch().acknowledged());
        } finally { docker.unpauseContainerCmd(searchContainer.getContainerId()).exec(); }
        // A different worker instance reconstructs its work entirely from the persisted outbox.
        assertEquals(2, processorAt(now.plusSeconds(10)).processNextBatch().acknowledged());
        assertEquals(0, outbox.count());
        mvc.perform(get("/api/products/search").param("query", "복구용새이름"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].price").value(2000));
        mvc.perform(get("/api/products/search").param("query", "장애중등록"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void safelyReplaysAfterIndexingSucceedsButAcknowledgementIsLost() throws Exception {
        var product = products.createProduct("재실행 검증 상품", 1000, 10);
        var event = outbox.findAll().getFirst();
        indexes.getObject().upsert(List.of(event.entry()));
        indexes.getObject().refresh();
        // Simulate the crash point after the remote write, before the local acknowledgement.
        assertEquals(1, outbox.count());
        assertEquals(1, processorAt(Instant.now()).processNextBatch().acknowledged());
        assertEquals(0, outbox.count());
        var stored = client.get(g -> g.index(ProductSearchIndex.INDEX).id(product.getId().toString()), ProductSearchDocument.class);
        assertEquals(event.getProductVersion(), stored.version());
        mvc.perform(get("/api/products/search").param("query", "재실행"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void demonstratesUnversionedRegressionAndProtectsAgainstOutOfOrderEvents() throws Exception {
        String comparisonIndex = "stockflow-unversioned-reproduction";
        var newer = new ProductSearchDocument(42, "최신이름");
        var older = new ProductSearchDocument(42, "이전이름");
        try {
            // This isolated comparison deliberately uses the unsafe approach, never the application index.
            client.index(i -> i.index(comparisonIndex).id("42").document(newer));
            client.index(i -> i.index(comparisonIndex).id("42").document(older));
            assertEquals("이전이름", client.get(g -> g.index(comparisonIndex).id("42"), ProductSearchDocument.class).source().name());
            indexes.getObject().upsert(List.of(new SearchIndexEntry(newer, 2)));
            indexes.getObject().upsert(List.of(new SearchIndexEntry(older, 1)));
            var protectedDocument = client.get(g -> g.index(ProductSearchIndex.INDEX).id("42"), ProductSearchDocument.class);
            assertEquals("최신이름", protectedDocument.source().name());
            assertEquals(2, protectedDocument.version());
        } finally {
            if (client.indices().exists(e -> e.index(comparisonIndex)).value()) client.indices().delete(d -> d.index(comparisonIndex));
        }
    }

    @Test
    void pendingOldEventsCannotOverwriteAManualSync() throws Exception {
        var product = products.createProduct("수동반영이전", 1000, 10);
        var oldEvent = outbox.findAll().getFirst();
        products.updateProduct(product.getId(), "수동반영최신", 2000);
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isOk());
        indexes.getObject().upsert(List.of(oldEvent.entry()));
        indexes.getObject().refresh();
        assertEquals("수동반영최신", client.get(g -> g.index(ProductSearchIndex.INDEX).id(product.getId().toString()), ProductSearchDocument.class).source().name());
        assertEquals(2, processorAt(Instant.now()).processNextBatch().acknowledged());
        assertEquals(0, outbox.count());
    }

    @Test
    void drainsMoreThanOneHundredPendingEventsWithoutLosingWork() throws Exception {
        for (int i = 0; i < 101; i++) products.createProduct("대기묶음 상품 " + i, i, i);
        var processor = processorAt(Instant.now());
        assertEquals(100, processor.processNextBatch().acknowledged());
        assertEquals(1, outbox.count());
        assertEquals(1, processor.processNextBatch().acknowledged());
        assertEquals(0, outbox.count());
        mvc.perform(get("/api/products/search").param("query", "대기묶음"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(101));
    }
}
