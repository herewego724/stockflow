package com.portfolio.stockflow.product.search;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "stockflow.search.enabled=false")
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
class ProductSearchDisabledTest {
    @Autowired MockMvc mvc;

    @Test
    void returnsServiceUnavailableWhenSearchIsDisabled() throws Exception {
        mvc.perform(get("/api/products/search").param("query", "상품")).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/products/search/sync").with(csrf())).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/products")).andExpect(status().isOk());
    }
}
