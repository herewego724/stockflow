package com.portfolio.stockflow.product.search;

import com.portfolio.stockflow.global.dto.PageResponse;
import com.portfolio.stockflow.product.domain.Product;
import com.portfolio.stockflow.product.dto.ProductResponse;
import com.portfolio.stockflow.product.repository.ProductRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProductSearchService {
    private final ProductRepository products;
    private final ObjectProvider<ProductSearchIndex> indexes;

    public ProductSearchService(ProductRepository products, ObjectProvider<ProductSearchIndex> indexes) {
        this.products = products;
        this.indexes = indexes;
    }

    private ProductSearchIndex index() {
        var index = indexes.getIfAvailable();
        if (index == null) throw new SearchUnavailableException();
        return index;
    }

    public PageResponse<ProductResponse> search(String query, int page, int size) {
        if (query == null || query.isBlank() || query.length() > 100) throw new IllegalArgumentException("검색어는 1~100자로 입력해 주세요.");
        if (page < 0 || size < 1 || size > 100 || ((long) page + 1) * size > 10000) {
            throw new IllegalArgumentException("검색은 처음 10,000건까지, 페이지당 1~100건을 조회할 수 있습니다.");
        }
        var result = index().search(query.strip(), page, size);
        var originals = products.findAllById(result.ids()).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        var content = result.ids().stream().filter(originals::containsKey).map(id -> ProductResponse.from(originals.get(id))).toList();
        int totalPages = (int) Math.min(10000 / size, result.total() / size + (result.total() % size == 0 ? 0 : 1));
        return new PageResponse<>(content, page, size, result.total(), totalPages, page + 1 < totalPages);
    }

    public SyncResponse sync() {
        var index = index();
        long upperId = products.findTopByOrderByIdDesc().map(Product::getId).orElse(0L);
        long cursor = 0;
        long count = 0;
        while (cursor < upperId) {
            var batch = products.findByIdGreaterThanAndIdLessThanEqualOrderByIdAsc(cursor, upperId, PageRequest.of(0, 200));
            if (batch.isEmpty()) break;
            index.upsert(batch.stream().map(SearchIndexEntry::from).toList());
            count += batch.size();
            cursor = batch.getLast().getId();
        }
        index.refresh();
        return new SyncResponse(count);
    }

    public record SyncResponse(long indexedCount) { }
}
