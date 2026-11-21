package com.novashop.search.application.handler;

import com.novashop.search.api.dto.SearchHit;
import com.novashop.search.application.query.SearchQuery;
import com.novashop.search.domain.repository.SearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 商品检索查询处理器。
 * <p>
 * 完整实现查询 OpenSearch；骨架阶段查内存仓储（预载 mock 文档）。
 */
@Component
@RequiredArgsConstructor
public class SearchHandler {

    private final SearchRepository searchRepository;

    public List<SearchHit> handle(SearchQuery query) {
        return searchRepository.search(query.getKeyword(), query.getPage(), query.getSize()).stream()
                .map(d -> SearchHit.builder()
                        .productId(d.getProductId())
                        .title(d.getTitle())
                        .minPriceAmount(d.getMinPriceAmount())
                        .status(d.getStatus())
                        .build())
                .collect(Collectors.toList());
    }
}
