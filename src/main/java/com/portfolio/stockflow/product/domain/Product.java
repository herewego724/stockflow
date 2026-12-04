package com.portfolio.stockflow.product.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.portfolio.stockflow.product.exception.InsufficientStockException;

@Entity
@Table(name = "products")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false)
    private long price;

    @Column(nullable = false)
    private int stockQuantity;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long version;

    protected Product() {
    }

    public Product(String name, long price, int stockQuantity) {
        changeDetails(name, price);

        if (stockQuantity < 0) {
            throw new IllegalArgumentException("재고 수량은 0 이상이어야 합니다.");
        }

        this.stockQuantity = stockQuantity;
    }

    public void changeDetails(String name, long price) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("상품명은 필수입니다.");
        }

        String normalizedName = name.strip();

        if (normalizedName.length() > 100) {
            throw new IllegalArgumentException("상품명은 100자 이하여야 합니다.");
        }

        if (price < 0) {
            throw new IllegalArgumentException("가격은 0원 이상이어야 합니다.");
        }

        this.name = normalizedName;
        this.price = price;
    }

    public void increaseStock(int quantity) {
        validateStockQuantity(quantity);

        if (quantity > Integer.MAX_VALUE - stockQuantity) {
            throw new IllegalArgumentException("재고 수량이 허용 범위를 초과합니다.");
        }

        stockQuantity += quantity;
    }

    public void decreaseStock(int quantity) {
        validateStockQuantity(quantity);

        if (stockQuantity < quantity) {
            throw new InsufficientStockException(stockQuantity, quantity);
        }

        stockQuantity -= quantity;
    }

    private void validateStockQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("입출고 수량은 1 이상이어야 합니다.");
        }
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public long getPrice() {
        return price;
    }

    public int getStockQuantity() {
        return stockQuantity;
    }

    public long getVersion() { return version; }
}
