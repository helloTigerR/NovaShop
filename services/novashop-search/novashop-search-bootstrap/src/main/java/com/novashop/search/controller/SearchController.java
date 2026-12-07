package com.novashop.search.controller;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.search.api.dto.SearchResponse;
import com.novashop.search.application.handler.SearchHandler;
import com.novashop.search.application.query.SearchQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 检索 REST 控制器，对应 contracts/openapi/search.yaml。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SearchController {

    private final SearchHandler searchHandler;

    @GetMapping("/search")
    public SearchResponse search(@RequestParam(required = false) String q,
                                 @RequestParam(required = false) String categoryId,
                                 @RequestParam(required = false) Long minPrice,
                                 @RequestParam(required = false) Long maxPrice,
                                 @RequestParam(defaultValue = "relevance") String sort,
                                 @RequestParam(defaultValue = "0") int from,
                                 @RequestParam(defaultValue = "20") int size,
                                 @RequestParam(required = false) String searchAfter) {
        if (q == null || q.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "q 不能为空");
        }
        return searchHandler.handle(SearchQuery.builder()
                .keyword(q)
                .categoryId(categoryId)
                .minPrice(minPrice)
                .maxPrice(maxPrice)
                .sort(sort)
                .from(from)
                .size(size)
                .searchAfter(searchAfter)
                .build());
    }
}
