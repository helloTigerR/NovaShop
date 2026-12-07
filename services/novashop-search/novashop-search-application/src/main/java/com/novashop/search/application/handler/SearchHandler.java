package com.novashop.search.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.search.api.dto.SearchHit;
import com.novashop.search.api.dto.SearchResponse;
import com.novashop.search.application.query.SearchQuery;
import com.novashop.search.domain.model.SearchCriteria;
import com.novashop.search.domain.model.SearchResult;
import com.novashop.search.domain.repository.SearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品检索查询处理器。
 * 分页约束（契约）：from+size ≤ 10000，超出需使用 searchAfter 深分页。
 */
@Component
@RequiredArgsConstructor
public class SearchHandler {

    private static final int MAX_WINDOW = 10000;

    private final SearchRepository searchRepository;

    public SearchResponse handle(SearchQuery query) {
        int from = Math.max(query.getFrom(), 0);
        int size = Math.min(Math.max(query.getSize(), 1), 100);
        if (from + size > MAX_WINDOW) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "from+size 不能超过 10000，请使用 searchAfter 深分页");
        }

        SearchCriteria criteria = SearchCriteria.builder()
                .keyword(query.getKeyword())
                .categoryId(query.getCategoryId())
                .minPrice(query.getMinPrice())
                .maxPrice(query.getMaxPrice())
                .sort(query.getSort())
                .from(from)
                .size(size)
                .searchAfter(query.getSearchAfter())
                .build();

        SearchResult result = searchRepository.search(criteria);
        List<SearchHit> hits = result.getHits().stream()
                .map(d -> SearchHit.builder()
                        .productId(d.getProductId())
                        .title(d.getTitle())
                        .categoryId(d.getCategoryId())
                        .categoryName(d.getCategoryName())
                        .priceAmount(d.getPriceAmount())
                        .coverUrl(d.getCoverUrl())
                        .salesCount(d.getSalesCount())
                        .highlight(toHighlight(d.getProductId(), result.getHighlights()))
                        .build())
                .collect(Collectors.toList());

        return new SearchResponse(hits, result.getTotal(), from, size,
                result.isDegraded(), result.getSearchAfter());
    }

    private static Map<String, List<String>> toHighlight(String productId, Map<String, List<String>> highlights) {
        if (highlights == null || !highlights.containsKey(productId)) {
            return null;
        }
        return Map.of("title", highlights.get(productId));
    }
}
