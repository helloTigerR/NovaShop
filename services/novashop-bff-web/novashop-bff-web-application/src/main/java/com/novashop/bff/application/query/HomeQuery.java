package com.novashop.bff.application.query;

import lombok.Builder;
import lombok.Data;

/** 首页查询（应用层输入）。 */
@Data
@Builder
public class HomeQuery {
    private String userId;
}
