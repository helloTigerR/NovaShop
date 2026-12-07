package com.novashop.search.domain.model;

import lombok.Value;

import java.util.List;
import java.util.Map;

/** 检索结果：命中项 + 总数 + 降级标记 + 深分页游标。 */
@Value
public class SearchResult {
    List<ProductDocument> hits;
    long total;
    /** OpenSearch 超时/异常时为 true，调用方据此降级展示。 */
    boolean degraded;
    String searchAfter;
    /** 标题高亮片段：productId → 高亮 HTML。 */
    Map<String, List<String>> highlights;

    public static SearchResult empty(boolean degraded) {
        return new SearchResult(List.of(), 0, degraded, null, Map.of());
    }
}
