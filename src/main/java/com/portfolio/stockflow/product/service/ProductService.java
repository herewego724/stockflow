package com.portfolio.stockflow.product.service;

import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.exception.ProductNotFoundException;
import com.portfolio.stockflow.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.portfolio.stockflow.product.domain.StockMovement;
import com.portfolio.stockflow.product.domain.StockMovementType;
import com.portfolio.stockflow.product.dto.StockMovementResponse;
import com.portfolio.stockflow.product.dto.StockFilter;
import com.portfolio.stockflow.product.dto.StockMovementFilter;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;

import java.util.ArrayList;
import com.portfolio.stockflow.product.repository.StockMovementRepository;
import com.portfolio.stockflow.product.search.SearchOutboxEvent;
import com.portfolio.stockflow.product.search.SearchOutboxRepository;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final SearchOutboxRepository searchOutboxRepository;

    public ProductService(
            ProductRepository productRepository,
            StockMovementRepository stockMovementRepository,
            SearchOutboxRepository searchOutboxRepository
    ) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.searchOutboxRepository = searchOutboxRepository;
    }

    @Transactional
    public Product createProduct(String name, long price, int stockQuantity) {
        Product product = productRepository.save(
                new Product(name, price, stockQuantity)
        );

        stockMovementRepository.save(
                new StockMovement(
                        product,
                        StockMovementType.INITIAL,
                        stockQuantity,
                        0
                )
        );

        enqueueSearch(product);
        return product;
    }

    @Transactional
    public Product increaseStock(long productId, int quantity) {
        Product product = findProductForUpdate(productId);
        int beforeQuantity = product.getStockQuantity();

        product.increaseStock(quantity);

        stockMovementRepository.save(
                new StockMovement(
                        product,
                        StockMovementType.INCREASE,
                        quantity,
                        beforeQuantity
                )
        );

        return product;
    }

    @Transactional
    public Product decreaseStock(long productId, int quantity) {
        Product product = findProductForUpdate(productId);
        int beforeQuantity = product.getStockQuantity();

        product.decreaseStock(quantity);

        stockMovementRepository.save(
                new StockMovement(
                        product,
                        StockMovementType.DECREASE,
                        quantity,
                        beforeQuantity
                )
        );

        return product;
    }

    @Transactional
    public Product updateProduct(long productId, String name, long price) {
        Product product = findProductForUpdate(productId);

        product.changeDetails(name, price);

        enqueueSearch(product);

        return product;
    }

    private void enqueueSearch(Product product) {
        // Flush assigns the JPA version; the product and outbox event still commit or roll back together.
        productRepository.flush();
        searchOutboxRepository.save(new SearchOutboxEvent(product));
    }

    private Product findProductForUpdate(long productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    public Product getProduct(long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }

    public Page<Product> getProducts(int page, int size) {
        return getProducts(page, size, StockFilter.ALL);
    }

    public Page<Product> getProducts(int page, int size, StockFilter stockFilter) {
        PageRequest pageRequest = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "id")
        );

        return switch (stockFilter) {
            case ALL -> productRepository.findAll(pageRequest);
            case OUT_OF_STOCK -> productRepository.findByStockQuantity(0, pageRequest);
            case LOW_STOCK -> productRepository.findByStockQuantityLessThanEqual(5, pageRequest);
        };
    }

    public Page<StockMovementResponse> getStockMovements(
            long productId,
            int page,
            int size
    ) {
        return getStockMovements(productId, page, size, new StockMovementFilter(null, null, null));
    }

    public Page<StockMovementResponse> getStockMovements(
            long productId,
            int page,
            int size,
            StockMovementFilter filter
    ) {
        if (!productRepository.existsById(productId)) {
            throw new ProductNotFoundException(productId);
        }

        PageRequest pageRequest = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "id")
        );

        var from = filter.fromInclusive();
        var to = filter.toExclusive();
        Specification<StockMovement> conditions = (root, query, builder) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(builder.equal(root.get("product").get("id"), productId));
            if (filter.type() != null) predicates.add(builder.equal(root.get("type"), filter.type()));
            if (from != null) predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) predicates.add(builder.lessThan(root.get("createdAt"), to));
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        return stockMovementRepository.findAll(conditions, pageRequest)
                .map(StockMovementResponse::from);
    }
}
