package com.portfolio.stockflow.product.controller;

import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.support.PostgresTestConfiguration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
@WithMockUser(roles = "USER")
class StockMovementFilterIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private ProductService products;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entities;

    @ParameterizedTest
    @CsvSource({"INITIAL,1", "INCREASE,2", "DECREASE,1"})
    void filtersEachMovementType(String type, int count) throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("type", type))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(count))
                .andExpect(jsonPath("$.content.length()").value(count))
                .andExpect(jsonPath("$.content[*].type").value(everyItem(is(type))));
    }

    @Test
    void includesBothKoreanDateBoundariesAndExcludesAdjacentDays() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("from", "2026-12-11").param("to", "2026-12-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(fixture.decreaseAtEnd()))
                .andExpect(jsonPath("$.content[1].id").value(fixture.increaseAtStart()));
    }

    @Test
    void supportsAnOpenEndedStartDate() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("from", "2026-12-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void supportsAnOpenEndedEndDate() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("to", "2026-12-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void combinesDatesAndType() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("from", "2026-12-11")
                        .param("to", "2026-12-11").param("type", "INCREASE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(fixture.increaseAtStart()));
    }

    @Test
    void filtersBeforePaginationAndDoesNotIncludeAnotherProduct() throws Exception {
        var fixture = boundaryFixture();
        Product other = products.createProduct("다른 상품", 1000, 0);
        products.increaseStock(other.getId(), 100);

        mvc.perform(get(historyPath(fixture)).param("type", "INCREASE").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.content[0].id").value(fixture.increaseNextDay()));
        mvc.perform(get(historyPath(fixture)).param("type", "INCREASE").param("size", "1").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.content[0].id").value(fixture.increaseAtStart()));
    }

    @Test
    void returnsAnEmptyPageWhenNothingMatches() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("from", "2026-12-13"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void rejectsReversedDates() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("from", "2026-12-12").param("to", "2026-12-11"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"from,2026-02-30", "to,not-a-date", "type,SALE", "from,0000-01-01", "to,+999999999-12-31"})
    void rejectsMalformedOrUnsupportedConditions(String name, String value) throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param(name, value))
                .andExpect(status().isBadRequest());
    }

    @Test
    void acceptsTheLastSupportedEndDateWithoutOverflow() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("to", "9999-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    @WithAnonymousUser
    void stillRequiresLoginForFilteredHistory() throws Exception {
        mvc.perform(get("/api/products/1/stock/movements").param("type", "INCREASE"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void administratorsCanReadFilteredHistory() throws Exception {
        var fixture = boundaryFixture();
        mvc.perform(get(historyPath(fixture)).param("type", "INITIAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void stillReturnsNotFoundForAMissingProduct() throws Exception {
        mvc.perform(get("/api/products/{id}/stock/movements", Long.MAX_VALUE).param("type", "INCREASE"))
                .andExpect(status().isNotFound());
    }

    private Fixture boundaryFixture() {
        Product product = products.createProduct("날짜 경계 상품", 1000, 10);
        products.increaseStock(product.getId(), 2);
        products.decreaseStock(product.getId(), 1);
        products.increaseStock(product.getId(), 1);
        var history = products.getStockMovements(product.getId(), 0, 100).getContent().reversed();
        entities.flush();
        String[] timestamps = {"2026-12-10T14:59:59.999999Z", "2026-12-10T15:00:00Z",
                "2026-12-11T14:59:59.999999Z", "2026-12-11T15:00:00Z"};
        for (int i = 0; i < timestamps.length; i++) {
            jdbc.update("update stock_movements set created_at = ? where id = ?",
                    OffsetDateTime.ofInstant(Instant.parse(timestamps[i]), ZoneOffset.UTC), history.get(i).id());
        }
        entities.clear();
        return new Fixture(product.getId(), history.get(1).id(), history.get(2).id(), history.get(3).id());
    }

    private String historyPath(Fixture fixture) {
        return "/api/products/" + fixture.productId() + "/stock/movements";
    }

    private record Fixture(long productId, Long increaseAtStart, Long decreaseAtEnd, Long increaseNextDay) { }
}
