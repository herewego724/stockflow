package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.product.repository.ProductRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductSearchServiceTest {
    @ParameterizedTest
    @CsvSource({"999,10,1000", "3332,3,3333", "99,100,100"})
    void doesNotOfferAPageOutsideTheElasticsearchResultWindow(int page, int size, int accessiblePages) {
        var index = mock(ProductSearchIndex.class);
        var products = mock(ProductRepository.class);
        var factory = new StaticListableBeanFactory(Map.of("searchIndex", index));
        var service = new ProductSearchService(products, factory.getBeanProvider(ProductSearchIndex.class));
        when(index.search("상품", page, size)).thenReturn(new ProductSearchIndex.SearchResult(List.of(), 10001));
        when(products.findAllById(List.of())).thenReturn(List.of());

        var result = service.search("상품", page, size);

        assertEquals(10001, result.totalElements());
        assertEquals(accessiblePages, result.totalPages());
        assertFalse(result.hasNext());
        assertThrows(IllegalArgumentException.class, () -> service.search("상품", page + 1, size));
    }
}
