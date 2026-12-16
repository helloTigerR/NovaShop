package com.novashop.search.infrastructure.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenSearchSearchRepositoryTest {

    private OpenSearchClient client;
    private ObjectMapper objectMapper;
    private OpenSearchSearchRepository repository;

    @BeforeEach
    void setUp() {
        client = mock(OpenSearchClient.class);
        objectMapper = new ObjectMapper();
        repository = new OpenSearchSearchRepository(client, objectMapper);
    }

    @Test
    void buildsFilteredSortedQueryAndMapsResponse() throws Exception {
        String json = """
                {"hits":{"total":{"value":1},"hits":[{
                  "_source":{"productId":"10001","title":"无线降噪耳机","categoryId":"20002",
                    "priceAmount":9950,"salesCount":1234,"status":"ON_SALE","version":2,
                    "indexedAt":"2026-12-01T00:00:00Z"},
                  "highlight":{"title":["无线降噪<em>耳</em><em>机</em>"]},
                  "sort":[9950,"10001"]
                }]}}
                """;
        when(client.search(eq(OpenSearchSearchRepository.INDEX), anyString()))
                .thenReturn(objectMapper.readTree(json));

        SearchResult result = repository.search(SearchCriteria.builder()
                .keyword("耳机").categoryId("20002").minPrice(1000L).maxPrice(10000L)
                .sort("price_asc").from(5).size(10).build());

        assertEquals(1, result.getTotal());
        assertEquals("10001", result.getHits().get(0).getProductId());
        assertEquals("9950,10001", result.getSearchAfter());
        assertEquals("无线降噪<em>耳</em><em>机</em>", result.getHighlights().get("10001").get(0));

        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(client).search(eq(OpenSearchSearchRepository.INDEX), queryCaptor.capture());
        JsonNode query = objectMapper.readTree(queryCaptor.getValue());
        assertEquals(5, query.path("from").asInt());
        assertEquals(10, query.path("size").asInt());
        assertEquals("and", query.at("/query/bool/must/0/match/title/operator").asText());
        assertEquals("ON_SALE", query.at("/query/bool/filter/0/term/status").asText());
        assertEquals("20002", query.at("/query/bool/filter/1/term/categoryId").asText());
        assertEquals(1000, query.at("/query/bool/filter/2/range/priceAmount/gte").asLong());
        assertEquals(10000, query.at("/query/bool/filter/2/range/priceAmount/lte").asLong());
        assertEquals("asc", query.at("/sort/0/priceAmount/order").asText());
    }

    @Test
    void upsertUsesExternalVersionAndIgnoresConflict() {
        when(client.indexDocument(eq(OpenSearchSearchRepository.INDEX), eq("10001"),
                anyString(), eq(2L))).thenReturn(409);
        ProductDocument doc = new ProductDocument("10001", "无线降噪耳机", "20002", null,
                9950, null, 1234, "ON_SALE", 2, Instant.parse("2026-12-01T00:00:00Z"));

        assertDoesNotThrow(() -> repository.upsert(doc));

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(client).indexDocument(eq(OpenSearchSearchRepository.INDEX), eq("10001"),
                bodyCaptor.capture(), eq(2L));
        JsonNode body = assertDoesNotThrow(() -> objectMapper.readTree(bodyCaptor.getValue()));
        assertEquals(2, body.path("version").asLong());
        assertEquals("无线降噪耳机", body.path("title").asText());
    }

    @Test
    void searchFailureReturnsDegradedEmptyResult() {
        when(client.search(eq(OpenSearchSearchRepository.INDEX), anyString()))
                .thenThrow(new IllegalStateException("timeout"));

        SearchResult result = repository.search(SearchCriteria.builder()
                .keyword("耳机").from(0).size(20).build());

        assertTrue(result.isDegraded());
        assertTrue(result.getHits().isEmpty());
        assertEquals(0, result.getTotal());
    }

    @Test
    void blankKeywordFallsBackToMatchAllWithStatusFilterOnly() throws Exception {
        JsonNode query = querySent(SearchCriteria.builder()
                .keyword("  ").from(0).size(20).build());

        assertTrue(query.at("/query/bool/must/0/match_all").isObject());
        assertEquals(1, query.at("/query/bool/filter").size());
        assertEquals("ON_SALE", query.at("/query/bool/filter/0/term/status").asText());
        assertEquals("desc", query.at("/sort/0/_score/order").asText());
        assertEquals("desc", query.at("/sort/1/productId/order").asText());
        assertTrue(query.path("track_total_hits").asBoolean());
        assertTrue(query.at("/highlight/fields/title").isObject());
        assertFalse(query.has("search_after"));
    }

    @Test
    void mapsEverySortVariantToItsFieldAndDirection() throws Exception {
        String[][] cases = {
                {"price_asc", "priceAmount", "asc"},
                {"price_desc", "priceAmount", "desc"},
                {"sales_desc", "salesCount", "desc"},
                {"newest", "indexedAt", "desc"},
                {"relevance", "_score", "desc"},
                {null, "_score", "desc"}
        };
        for (String[] c : cases) {
            JsonNode query = querySent(SearchCriteria.builder()
                    .keyword("耳机").sort(c[0]).from(0).size(20).build());

            assertEquals(c[2], query.at("/sort/0/" + c[1] + "/order").asText(), "sort=" + c[0]);
            assertEquals("desc", query.at("/sort/1/productId/order").asText(), "sort=" + c[0]);
            assertEquals(2, query.path("sort").size(), "sort=" + c[0]);
        }
    }

    @Test
    void searchAfterIsSplitIntoOrderedValues() throws Exception {
        JsonNode query = querySent(SearchCriteria.builder()
                .keyword("耳机").sort("newest").from(0).size(20)
                .searchAfter("2026-12-01T00:00:00Z,10001").build());

        assertEquals("2026-12-01T00:00:00Z", query.at("/search_after/0").asText());
        assertEquals("10001", query.at("/search_after/1").asText());
        assertEquals(2, query.path("search_after").size());
    }

    @Test
    void priceRangeSupportsOpenEndedBounds() throws Exception {
        JsonNode minOnly = querySent(SearchCriteria.builder()
                .keyword("耳机").minPrice(1000L).from(0).size(20).build());
        assertEquals(1000, minOnly.at("/query/bool/filter/1/range/priceAmount/gte").asLong());
        assertFalse(minOnly.at("/query/bool/filter/1/range/priceAmount").has("lte"));

        JsonNode maxOnly = querySent(SearchCriteria.builder()
                .keyword("耳机").maxPrice(10000L).from(0).size(20).build());
        assertEquals(10000, maxOnly.at("/query/bool/filter/1/range/priceAmount/lte").asLong());
        assertFalse(maxOnly.at("/query/bool/filter/1/range/priceAmount").has("gte"));
    }

    private JsonNode querySent(SearchCriteria criteria) throws Exception {
        when(client.search(eq(OpenSearchSearchRepository.INDEX), anyString()))
                .thenReturn(objectMapper.readTree("{\"hits\":{\"total\":{\"value\":0},\"hits\":[]}}"));

        repository.search(criteria);

        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(client, atLeastOnce()).search(eq(OpenSearchSearchRepository.INDEX), queryCaptor.capture());
        return objectMapper.readTree(queryCaptor.getAllValues().getLast());
    }
}
