package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.global.dto.PageResponse;
import com.portfolio.stockflow.product.dto.ProductResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products/search")
public class ProductSearchController {
    private final ProductSearchService search;

    public ProductSearchController(ProductSearchService search) { this.search = search; }

    @GetMapping
    public PageResponse<ProductResponse> search(@RequestParam("query") String query,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return search.search(query, page, size);
    }

    @PostMapping("/sync")
    public ProductSearchService.SyncResponse sync() { return search.sync(); }
}
