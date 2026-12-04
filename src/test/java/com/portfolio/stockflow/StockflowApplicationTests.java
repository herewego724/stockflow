package com.portfolio.stockflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class StockflowApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void statusEndpointAllowsAnonymousAccess() throws Exception {
		mockMvc.perform(get("/api/status"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.service").value("StockFlow"))
				.andExpect(jsonPath("$.message")
						.value("서버가 정상적으로 실행 중입니다."));
	}

	@Test
	void otherEndpointsRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/products"))
				.andExpect(status().isUnauthorized());
	}

	@ParameterizedTest
	@ValueSource(strings = {"/", "/index.html", "/signup.html", "/products.html", "/product.html", "/product-create.html", "/product-edit.html", "/assets/auth.css", "/assets/login.js", "/assets/signup.js", "/assets/products.css", "/assets/products.js", "/assets/product.js", "/assets/stock-history.js", "/assets/product-create.js", "/assets/product-edit.js", "/assets/stock-change.js", "/dashboard.html", "/assets/dashboard.js", "/assets/dashboard.css"})
	void loginPageAndItsResourcesAllowAnonymousAccess(String path) throws Exception {
		mockMvc.perform(get(path)).andExpect(status().isOk());
		mockMvc.perform(head(path)).andExpect(status().isOk());
	}
}
