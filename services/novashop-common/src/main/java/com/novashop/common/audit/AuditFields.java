package com.novashop.common.audit;

import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * 审计字段基类（纯 POJO，无 JPA 注解）。
 * <p>
 * 遵循 docs/05 §2.2：domain 层不得出现 @Entity/@MappedSuperclass 等持久化注解。
 * 持久化映射由 infrastructure 层的 JPA Entity 通过组合或继承本类并自行加注解完成。
 * <p>
 * 由基础设施层自动填充：createBy/updateBy（来自 RequestContext）、createTime/updateTime（来自 ClockProvider）。
 */
@Getter
@Setter
public abstract class AuditFields {

    private String createBy;
    private Instant createTime;
    private String updateBy;
    private Instant updateTime;
}
