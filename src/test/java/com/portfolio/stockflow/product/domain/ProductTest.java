package com.portfolio.stockflow.product.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import com.portfolio.stockflow.product.exception.InsufficientStockException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductTest {

    @Test
    void createsProductAndTrimsName() {
        Product product = new Product("  무선 키보드  ", 15000, 10);

        assertEquals("무선 키보드", product.getName());
        assertEquals(15000L, product.getPrice());
        assertEquals(10, product.getStockQuantity());
    }

    @Test
    void acceptsNameOf100CharactersAndZeroPriceAndStock() {
        String name = "가".repeat(100);

        Product product = new Product(name, 0, 0);

        assertEquals(name, product.getName());
        assertEquals(0L, product.getPrice());
        assertEquals(0, product.getStockQuantity());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t", "\n"})
    void rejectsBlankName(String name) {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Product(name, 15000, 10)
        );
    }

    @Test
    void rejectsNameLongerThan100Characters() {
        String name = "가".repeat(101);

        assertThrows(
                IllegalArgumentException.class,
                () -> new Product(name, 15000, 10)
        );
    }

    @Test
    void rejectsNegativePrice() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Product("무선 키보드", -1, 10)
        );
    }

    @Test
    void rejectsNegativeStock() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Product("무선 키보드", 15000, -1)
        );
    }
    @Test
    void changesDetailsAndKeepsStock() {
        Product product = new Product("무선 키보드", 15000, 10);

        product.changeDetails("  기계식 키보드  ", 25000);

        assertEquals("기계식 키보드", product.getName());
        assertEquals(25000L, product.getPrice());
        assertEquals(10, product.getStockQuantity());
    }

    @Test
    void rejectsNegativePriceWithoutChangingDetails() {
        Product product = new Product("무선 키보드", 15000, 10);

        assertThrows(
                IllegalArgumentException.class,
                () -> product.changeDetails("새 상품명", -1)
        );

        assertEquals("무선 키보드", product.getName());
        assertEquals(15000L, product.getPrice());
        assertEquals(10, product.getStockQuantity());
    }

    @Test
    void increasesAndDecreasesStock() {
        Product product = new Product("무선 키보드", 15000, 10);

        product.increaseStock(5);
        assertEquals(15, product.getStockQuantity());

        product.decreaseStock(15);
        assertEquals(0, product.getStockQuantity());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void rejectsInvalidStockQuantity(int quantity) {
        Product product = new Product("무선 키보드", 15000, 10);

        assertThrows(
                IllegalArgumentException.class,
                () -> product.increaseStock(quantity)
        );
        assertEquals(10, product.getStockQuantity());

        assertThrows(
                IllegalArgumentException.class,
                () -> product.decreaseStock(quantity)
        );
        assertEquals(10, product.getStockQuantity());
    }

    @Test
    void rejectsStockDecreaseWhenInsufficient() {
        Product product = new Product("무선 키보드", 15000, 10);

        assertThrows(
                InsufficientStockException.class,
                () -> product.decreaseStock(11)
        );

        assertEquals(10, product.getStockQuantity());
    }

    @Test
    void rejectsStockIncreaseOverflow() {
        Product product = new Product("무선 키보드", 15000, Integer.MAX_VALUE);

        assertThrows(
                IllegalArgumentException.class,
                () -> product.increaseStock(1)
        );

        assertEquals(Integer.MAX_VALUE, product.getStockQuantity());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t", "\n"})
    void rejectsBlankNameWithoutChangingDetails(String name) {
        Product product = new Product("무선 키보드", 15000, 10);

        assertThrows(
                IllegalArgumentException.class,
                () -> product.changeDetails(name, 25000)
        );

        assertEquals("무선 키보드", product.getName());
        assertEquals(15000L, product.getPrice());
        assertEquals(10, product.getStockQuantity());
    }

}