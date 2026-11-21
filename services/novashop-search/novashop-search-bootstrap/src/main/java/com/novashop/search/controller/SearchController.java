package com.novashop.search.controller;

import com.novashop.common.web.ApiResponse;
import com.novashop.search.api.dto.SearchHit;
import com.novashop.search.application.handler.SearchHandler;
import com.novashop.search.application.query.SearchQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 检索 REST 控制器。对应 contracts/openapi/search.yaml。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SearchController {

    private final SearchHandler searchHandler;

    @GetMapping("/search")
    public ApiResponse<List<SearchHit>> search(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(searchHandler.handle(SearchQuery.builder()
                .keyword(q).page(page).size(size).build()));
    }
}
