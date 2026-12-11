package com.portfolio.stockflow.product.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import com.portfolio.stockflow.product.service.ProductService;
import org.junit.jupiter.params.provider.CsvSource;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import org.springframework.context.annotation.Import;
import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.repository.ProductRepository;
import org.springframework.transaction.annotation.Propagation;
import com.portfolio.stockflow.product.repository.StockMovementRepository;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Import(PostgresTestConfiguration.class)
class ProductControllerTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    private static final String VALID_REQUEST = """
            {
                "name": "무선 키보드",
                "price": 15000,
                "stockQuantity": 10
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    private static final String VALID_UPDATE_REQUEST = """
        {
            "name": "기계식 키보드",
            "price": 25000
        }
        """;

    @Test
    void createsAndFindsProduct() throws Exception {
        String location = mockMvc.perform(post("/api/products")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andReturn()
                .getResponse()
                .getHeader("Location");

        assertNotNull(location);

        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("무선 키보드"))
                .andExpect(jsonPath("$.price").value(15000))
                .andExpect(jsonPath("$.stockQuantity").value(10));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\" \",\"price\":15000,\"stockQuantity\":10}",
            "{\"price\":15000,\"stockQuantity\":10}",
            "{\"name\":\"키보드\",\"price\":-1,\"stockQuantity\":10}",
            "{\"name\":\"키보드\",\"stockQuantity\":10}",
            "{\"name\":\"키보드\",\"price\":15000,\"stockQuantity\":-1}",
            "{\"name\":\"키보드\",\"price\":15000}"
    })
    void rejectsInvalidRequests(String request) throws Exception {
        mockMvc.perform(post("/api/products")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void returnsNotFoundForMissingProduct() throws Exception {
        mockMvc.perform(get("/api/products/{productId}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value(
                        "상품을 찾을 수 없습니다. 상품 번호: " + Long.MAX_VALUE
                ));
    }

    @Test
    void rejectsCreationWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    void returnsProductsInPagesWithNewestFirst() throws Exception {
        productService.createProduct("상품 A", 1000, 1);
        productService.createProduct("상품 B", 2000, 2);
        productService.createProduct("상품 C", 3000, 3);

        mockMvc.perform(get("/api/products")
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("상품 C"))
                .andExpect(jsonPath("$.content[1].name").value("상품 B"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(get("/api/products")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("상품 A"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void returnsEmptyPageWithDefaultSettings() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void updatesProductAndPersistsChanges() throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);
        try {
            String originalHistory = mockMvc.perform(get("/api/products/{productId}/stock/movements", product.getId()))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            mockMvc.perform(put("/api/products/{productId}", product.getId())
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(VALID_UPDATE_REQUEST))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("기계식 키보드"))
                    .andExpect(jsonPath("$.price").value(25000))
                    .andExpect(jsonPath("$.stockQuantity").value(10));

            mockMvc.perform(get("/api/products/{productId}", product.getId()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("기계식 키보드"))
                    .andExpect(jsonPath("$.price").value(25000))
                    .andExpect(jsonPath("$.stockQuantity").value(10));

            assertEquals(originalHistory,
                    mockMvc.perform(get("/api/products/{productId}/stock/movements", product.getId()))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        } finally {
            stockMovementRepository.deleteByProduct_Id(product.getId());
            productRepository.deleteById(product.getId());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\" \",\"price\":25000}",
            "{\"price\":25000}",
            "{\"name\":\"기계식 키보드\",\"price\":-1}",
            "{\"name\":\"기계식 키보드\"}",
            "{\"name\":\"기계식 키보드\",\"price\":null}"
    })
    void rejectsInvalidUpdateWithoutChangingProduct(String request) throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        mockMvc.perform(put("/api/products/{productId}", product.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/products/{productId}", product.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("무선 키보드"))
                .andExpect(jsonPath("$.price").value(15000))
                .andExpect(jsonPath("$.stockQuantity").value(10));
    }

    @Test
    void returnsNotFoundWhenUpdatingMissingProduct() throws Exception {
        mockMvc.perform(put("/api/products/{productId}", Long.MAX_VALUE)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_UPDATE_REQUEST))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20",
            "0, 0",
            "0, 101",
            "abc, 20"
    })
    void rejectsInvalidPaginationParameters(
            String page,
            String size
    ) throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @ParameterizedTest
    @CsvSource({
            "increase, 5, 15",
            "decrease, 4, 6"
    })
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void changesStockAndPersists(
            String operation,
            int quantity,
            int expectedStock
    ) throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        try {
            mockMvc.perform(post(
                            "/api/products/{productId}/stock/{operation}",
                            product.getId(),
                            operation
                    )
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"quantity\":%d}".formatted(quantity)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.stockQuantity").value(expectedStock))
                    .andExpect(jsonPath("$.name").value("무선 키보드"))
                    .andExpect(jsonPath("$.price").value(15000));

            assertStockQuantity(product.getId(), expectedStock);
            assertMovementCount(product.getId(), 2);
        } finally {
            stockMovementRepository.deleteByProduct_Id(product.getId());
            productRepository.deleteById(product.getId());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "increase, {}",
            "increase, {\"quantity\":null}",
            "increase, {\"quantity\":0}",
            "increase, {\"quantity\":-1}",
            "decrease, {}",
            "decrease, {\"quantity\":null}",
            "decrease, {\"quantity\":0}",
            "decrease, {\"quantity\":-1}"
    })
    void rejectsInvalidStockRequests(
            String operation,
            String request
    ) throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        mockMvc.perform(post(
                        "/api/products/{productId}/stock/{operation}",
                        product.getId(),
                        operation
                )
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertStockQuantity(product.getId(), 10);
        assertMovementCount(product.getId(), 1);
    }

    @Test
    void rejectsDecreaseWhenStockIsInsufficient() throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        mockMvc.perform(post(
                        "/api/products/{productId}/stock/decrease",
                        product.getId()
                )
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":11}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertStockQuantity(product.getId(), 10);
        assertMovementCount(product.getId(), 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"increase", "decrease"})
    void returnsNotFoundForStockChangeOfMissingProduct(
            String operation
    ) throws Exception {
        mockMvc.perform(post(
                        "/api/products/{productId}/stock/{operation}",
                        Long.MAX_VALUE,
                        operation
                )
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void rejectsStockIncreaseBeyondIntegerLimit() throws Exception {
        Product product = productService.createProduct(
                "무선 키보드",
                15000,
                Integer.MAX_VALUE
        );

        mockMvc.perform(post(
                        "/api/products/{productId}/stock/increase",
                        product.getId()
                )
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertStockQuantity(product.getId(), Integer.MAX_VALUE);
        assertMovementCount(product.getId(), 1);
    }

    @Test
    void returnsStockHistoryWithSnapshotsAndPagination() throws Exception {
        Product product = productService.createProduct("무선 키보드", 15000, 10);

        productService.increaseStock(product.getId(), 5);
        productService.decreaseStock(product.getId(), 3);
        productService.createProduct("다른 상품", 1000, 99);

        mockMvc.perform(get(
                        "/api/products/{productId}/stock/movements",
                        product.getId()
                )
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("DECREASE"))
                .andExpect(jsonPath("$.content[0].quantity").value(3))
                .andExpect(jsonPath("$.content[0].beforeQuantity").value(15))
                .andExpect(jsonPath("$.content[0].afterQuantity").value(12))
                .andExpect(jsonPath("$.content[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.content[1].type").value("INCREASE"))
                .andExpect(jsonPath("$.content[1].quantity").value(5))
                .andExpect(jsonPath("$.content[1].beforeQuantity").value(10))
                .andExpect(jsonPath("$.content[1].afterQuantity").value(15))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(get(
                        "/api/products/{productId}/stock/movements",
                        product.getId()
                )
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("INITIAL"))
                .andExpect(jsonPath("$.content[0].quantity").value(10))
                .andExpect(jsonPath("$.content[0].beforeQuantity").value(0))
                .andExpect(jsonPath("$.content[0].afterQuantity").value(10))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void returnsNotFoundForHistoryOfMissingProduct() throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/stock/movements",
                        Long.MAX_VALUE
                ))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @ParameterizedTest
    @CsvSource({"ALL,5", "OUT_OF_STOCK,1", "LOW_STOCK,3"})
    @WithMockUser(roles = "USER")
    void filtersTheWholeCatalogByStock(String filter, int expectedCount) throws Exception {
        for (int stock : new int[]{0, 1, 5, 6, Integer.MAX_VALUE}) {
            productService.createProduct("재고 " + stock, 1000, stock);
        }

        mockMvc.perform(get("/api/products").param("stock", filter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedCount))
                .andExpect(jsonPath("$.content.length()").value(expectedCount));
    }

    @Test
    void paginatesFilteredProductsAndReflectsStockChanges() throws Exception {
        Product zero = productService.createProduct("품절", 1000, 0);
        Product one = productService.createProduct("1개", 1000, 1);
        Product five = productService.createProduct("5개", 1000, 5);
        productService.createProduct("충분", 1000, 6);

        mockMvc.perform(get("/api/products").param("stock", "LOW_STOCK").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].id").value(five.getId()))
                .andExpect(jsonPath("$.content[1].id").value(one.getId()))
                .andExpect(jsonPath("$.hasNext").value(true));
        mockMvc.perform(get("/api/products").param("stock", "LOW_STOCK")
                        .param("size", "2").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(zero.getId()));

        productService.increaseStock(zero.getId(), 6);
        productService.decreaseStock(five.getId(), 5);
        mockMvc.perform(get("/api/products").param("stock", "OUT_OF_STOCK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(five.getId()));
        mockMvc.perform(get("/api/products").param("stock", "LOW_STOCK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void rejectsAnUnknownStockFilter() throws Exception {
        mockMvc.perform(get("/api/products").param("stock", "UNKNOWN"))
                .andExpect(status().isBadRequest());
    }

    private void assertMovementCount(long productId, int expectedCount)
            throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/stock/movements",
                        productId
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedCount));
    }

    private void assertStockQuantity(long productId, int expectedStock)
            throws Exception {
        mockMvc.perform(get("/api/products/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(expectedStock));
    }

}
