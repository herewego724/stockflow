package com.portfolio.stockflow.product.controller;

import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.dto.ProductCreateRequest;
import com.portfolio.stockflow.product.dto.ProductResponse;
import com.portfolio.stockflow.product.dto.StockFilter;
import com.portfolio.stockflow.product.dto.StockMovementFilter;
import com.portfolio.stockflow.product.domain.StockMovementType;
import org.springframework.format.annotation.DateTimeFormat;
import com.portfolio.stockflow.product.service.ProductService;
import com.portfolio.stockflow.product.dto.ProductUpdateRequest;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import com.portfolio.stockflow.product.dto.ProductPageResponse;
import com.portfolio.stockflow.product.dto.StockChangeRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;
import com.portfolio.stockflow.global.dto.PageResponse;
import com.portfolio.stockflow.product.dto.StockMovementResponse;

import java.net.URI;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
            @Valid @RequestBody ProductCreateRequest request
    ) {
        Product product = productService.createProduct(
                request.name(),
                request.price(),
                request.stockQuantity()
        );

        URI location = URI.create("/api/products/" + product.getId());

        return ResponseEntity.created(location)
                .body(ProductResponse.from(product));
    }

    @GetMapping("/{productId}")
    public ProductResponse getProduct(
            @PathVariable("productId") long productId
    ) {
        Product product = productService.getProduct(productId);

        return ProductResponse.from(product);
    }

    @GetMapping
    public ProductPageResponse getProducts(
            @RequestParam(name = "page", defaultValue = "0")
            @Min(0) int page,

            @RequestParam(name = "size", defaultValue = "20")
            @Min(1) @Max(100) int size,

            @RequestParam(name = "stock", defaultValue = "ALL") StockFilter stock
    ) {
        return ProductPageResponse.from(
                productService.getProducts(page, size, stock)
        );
    }

    @GetMapping("/{productId}/stock/movements")
    public PageResponse<StockMovementResponse> getStockMovements(
            @PathVariable("productId") long productId,

            @RequestParam(name = "page", defaultValue = "0")
            @Min(0) int page,

            @RequestParam(name = "size", defaultValue = "20")
            @Min(1) @Max(100) int size,

            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,

            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,

            @RequestParam(name = "type", required = false) StockMovementType type
    ) {
        return PageResponse.from(
                productService.getStockMovements(productId, page, size, new StockMovementFilter(from, to, type))
        );
    }

    @PutMapping("/{productId}")
    public ProductResponse updateProduct(
            @PathVariable("productId") long productId,
            @Valid @RequestBody ProductUpdateRequest request
    ) {
        Product product = productService.updateProduct(
                productId,
                request.name(),
                request.price()
        );

        return ProductResponse.from(product);
    }

    @PostMapping("/{productId}/stock/increase")
    public ProductResponse increaseStock(
            @PathVariable("productId") long productId,
            @Valid @RequestBody StockChangeRequest request
    ) {
        Product product = productService.increaseStock(
                productId,
                request.quantity()
        );

        return ProductResponse.from(product);
    }

    @PostMapping("/{productId}/stock/decrease")
    public ProductResponse decreaseStock(
            @PathVariable("productId") long productId,
            @Valid @RequestBody StockChangeRequest request
    ) {
        Product product = productService.decreaseStock(
                productId,
                request.quantity()
        );

        return ProductResponse.from(product);
    }
}
