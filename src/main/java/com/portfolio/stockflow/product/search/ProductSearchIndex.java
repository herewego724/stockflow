package com.portfolio.stockflow.product.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

@Component
@ConditionalOnProperty(name = "stockflow.search.enabled", havingValue = "true")
public class ProductSearchIndex {
    public static final String INDEX = "stockflow-products-v2";
    private final ElasticsearchClient client;

    public ProductSearchIndex(ElasticsearchClient client) { this.client = client; }

    private void ensureIndex() throws IOException {
        if (client.indices().exists(e -> e.index(INDEX)).value()) return;
        try (var definition = new ClassPathResource("search/products-index.json").getInputStream()) {
            client.indices().create(c -> c.index(INDEX).withJson(definition));
        } catch (ElasticsearchException exception) {
            if (!"resource_already_exists_exception".equals(exception.error().type())) throw exception;
        }
    }

    public SearchResult search(String query, int page, int size) {
        try {
            ensureIndex();
            var response = client.search(s -> s.index(INDEX).from(page * size).size(size)
                    .trackTotalHits(t -> t.enabled(true))
                    .sort(sort -> sort.field(f -> f.field("id").order(SortOrder.Desc)))
                    .query(q -> q.multiMatch(m -> m.fields("name", "name.prefix").query(query).operator(Operator.And))),
                    ProductSearchDocument.class);
            return new SearchResult(response.hits().hits().stream().map(hit -> {
                if (hit.source() == null) throw new SearchUnavailableException();
                return hit.source().id();
            }).toList(), response.hits().total().value());
        } catch (IOException | ElasticsearchException exception) {
            throw new SearchUnavailableException(exception);
        }
    }

    public void upsert(List<SearchIndexEntry> documents) {
        try {
            ensureIndex();
            if (documents.isEmpty()) return;
            List<BulkOperation> operations = documents.stream().map(entry -> BulkOperation.of(b -> b
                    .index(i -> i.index(INDEX).id(Long.toString(entry.document().id()))
                            .version(entry.version()).versionType(VersionType.External).document(entry.document())))).toList();
            var response = client.bulk(b -> b.operations(operations));
            boolean failed = response.items().stream().anyMatch(item -> item.error() != null
                    && !(item.status() == 409 && "version_conflict_engine_exception".equals(item.error().type())));
            if (failed) throw new SearchUnavailableException();
        } catch (IOException | ElasticsearchException exception) {
            throw new SearchUnavailableException(exception);
        }
    }

    public void refresh() {
        try {
            ensureIndex();
            client.indices().refresh(r -> r.index(INDEX));
        } catch (IOException | ElasticsearchException exception) {
            throw new SearchUnavailableException(exception);
        }
    }

    public record SearchResult(List<Long> ids, long total) { }
}
