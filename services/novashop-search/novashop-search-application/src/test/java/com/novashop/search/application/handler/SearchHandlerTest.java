package com.novashop.search.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.search.api.dto.SearchResponse;
import com.novashop.search.application.query.SearchQuery;
import com.novashop.search.domain.model.ProductDocument;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;
import com.novashop.search.domain.repository.SearchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SearchHandlerTest {

    private SearchRepository repository;
    private SearchHandler handler;

    @BeforeEach
    void setUp() {
        repository = mock(SearchRepository.class);
        handler = new SearchHandler(repository);
    }

    @Test
    void mapsHitsPaginationAndHighlight() {
        ProductDocument doc = new ProductDocument("10001", "无线降噪耳机", "20002", "耳机",
                9950, "https://cdn.example.com/p.jpg", 1234, "ON_SALE", 2,
                Instant.parse("2026-12-01T00:00:00Z"));
        when(repository.search(any())).thenReturn(new SearchResult(List.of(doc), 26, false,
                "9950,10001", Map.of("10001", List.of("无线降噪<em>耳</em><em>机</em>"))));

        SearchResponse response = handler.handle(SearchQuery.builder()
                .keyword("耳机").categoryId("20002").minPrice(1000L).maxPrice(10000L)
                .sort("relevance").from(10).size(10).build());

        assertEquals(1, response.getData().size());
        assertEquals("10001", response.getData().get(0).getProductId());
        assertEquals("无线降噪<em>耳</em><em>机</em>",
                response.getData().get(0).getHighlight().get("title").get(0));
        assertEquals(26, response.getTotal());
        assertEquals(3, response.getTotalPages());
        assertEquals(10, response.getFrom());
        assertEquals(10, response.getSize());
        assertEquals("9950,10001", response.getSearchAfter());
        assertFalse(response.isDegraded());

        ArgumentCaptor<SearchCriteria> captor = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(repository).search(captor.capture());
        assertEquals("耳机", captor.getValue().getKeyword());
        assertEquals("20002", captor.getValue().getCategoryId());
        assertEquals(1000L, captor.getValue().getMinPrice());
        assertEquals(10000L, captor.getValue().getMaxPrice());
    }

    @Test
    void rejectsDeepFromSizeWindow() {
        BusinessException ex = assertThrows(BusinessException.class, () -> handler.handle(
                SearchQuery.builder().keyword("耳机").from(9999).size(2).build()));

        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        verifyNoInteractions(repository);
    }

    @Test
    void clampsPageAndPropagatesDegradedResult() {
        when(repository.search(any())).thenReturn(SearchResult.empty(true));

        SearchResponse response = handler.handle(SearchQuery.builder()
                .keyword("耳机").from(-1).size(1000).build());

        assertEquals(0, response.getFrom());
        assertEquals(100, response.getSize());
        assertEquals(0, response.getTotal());
        assertTrue(response.getData().isEmpty());
        assertTrue(response.isDegraded());

        ArgumentCaptor<SearchCriteria> captor = ArgumentCaptor.forClass(SearchCriteria.class);
        verify(repository).search(captor.capture());
        assertEquals(0, captor.getValue().getFrom());
        assertEquals(100, captor.getValue().getSize());
    }
}
