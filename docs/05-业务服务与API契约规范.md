# 05 业务服务与 API 契约规范

> 本章定义"服务内部怎么组织"和"服务之间怎么约定"。前者决定代码是否可维护，后者决定系统能否独立演进。

---

## 1. 领域划分与上下文映射

```mermaid
flowchart LR
  subgraph CORE["核心域"]
    ORDER["order<br/>交易编排"]
    PAY["payment<br/>支付与对账"]
    INV["inventory<br/>库存一致性"]
  end
  subgraph SUPPORT["支撑域"]
    IDS["identity"]
    CAT["catalog"]
    CART["cart"]
    SRH["search"]
  end
  subgraph GENERIC["通用域"]
    NTF["notification"]
    BFF["bff-web"]
  end
  BFF -->|"REST 聚合"| ORDER & CAT & CART & SRH & IDS
  ORDER -->|"gRPC 同步"| INV & CAT
  ORDER -->|"事件"| PAY
  PAY -->|"事件"| ORDER
  CAT -->|"CDC 事件"| SRH
  ORDER & PAY & INV -->|"事件"| NTF
```

### 1.1 上下文映射关系

| 上游 | 下游 | 关系 | 集成方式 | 防腐措施 |
|---|---|---|---|---|
| catalog | search | 发布/订阅 | CDC → Kafka | search 只依赖事件契约，不依赖 catalog 表 |
| catalog | order | 客户/供应商 | gRPC 查询价格快照 | 订单保存价格快照，不实时回查 |
| inventory | order | 客户/供应商 | gRPC 预占/释放 | 订单只持有 `reservationId` |
| order | payment | 发布/订阅 + 同步创建 | 事件 + REST | 支付单独立建模 |
| payment | order | 发布/订阅 | 事件 | 订单状态机消费支付结果 |
| order/payment/inventory | notification | 发布/订阅 | Kafka | 通知只依赖事件，不反向调用 |

**边界规则**

1. 跨上下文禁止共享实体类、共享表、共享事务。
2. 上游模型变更不得直接传导，下游必须有自己的模型与转换层。
3. 同步调用只用于"需要立即结果"的路径；其余一律事件化。

### 1.2 服务清单与接口所有权

| 服务 | 对外 REST 前缀 | 内部 gRPC | 生产事件 | 消费事件 |
|---|---|---|---|---|
| bff-web | `/api/v1/*` | — | — | — |
| identity | `/api/v1/auth/*`、`/api/v1/users/*` | `IdentityService` | `user.registered` | — |
| catalog | `/api/v1/products/*`、`/api/v1/categories/*` | `CatalogService` | `product.changed`（Outbox） | — |
| search | `/api/v1/search` | — | — | `product.changed` |
| inventory | —（仅内部） | `InventoryService` | `stock.reserved/released/deducted` | `order.closed` |
| cart | `/api/v1/cart/*` | — | — | — |
| order | `/api/v1/orders/*` | `OrderService` | `order.created/paid/closed` | `payment.succeeded/failed` |
| payment | `/api/v1/payments/*`、回调 | `PaymentService` | `payment.succeeded/failed` | `order.created` |
| notification | —（内部） | — | — | 多域事件 |

---

## 2. 代码组织规范（每个服务）

### 2.1 模块结构

```
novashop-order/
├── order-api/                 # 对外契约：DTO、Feign/gRPC stub、事件 schema 引用
├── order-domain/              # 纯领域：实体、值对象、聚合、领域服务、仓储接口
├── order-application/         # 用例编排：命令/查询、事务边界、Saga 步骤
├── order-infrastructure/      # 适配器：JPA/MyBatis、Kafka、Redis、外部客户端
├── order-bootstrap/           # 启动、配置、Bean 装配、健康检查
└── order-test/                # 单元、集成、契约、组件测试
```

### 2.2 分层职责与依赖方向

| 层 | 允许依赖 | 职责 | 禁止 |
|---|---|---|---|
| api | 无（仅 DTO/契约） | 请求/响应模型、错误码 | 依赖 domain |
| domain | api（只读 DTO 转换可选） | 业务规则、状态机、不变量 | 依赖框架、数据库、HTTP |
| application | domain、api | 用例编排、事务、发布事件 | 写 SQL、直接调 HTTP |
| infrastructure | domain、application | 实现仓储、消息、缓存、RPC | 承载业务规则 |
| bootstrap | 全部 | 装配与配置 | 业务逻辑 |

**依赖铁律**：`domain` 必须能脱离 Spring 单独编译与单测；出现 `@Autowired`、`@Transactional`、`@Entity` 说明分层已破。

### 2.3 包命名

```
com.novashop.order
├── api.dto / api.event
├── domain.model / domain.service / domain.repository / domain.event
├── application.command / application.query / application.saga
├── infrastructure.persistence / infrastructure.messaging / infrastructure.client
└── bootstrap.config
```

### 2.4 聚合与状态机（以订单为例）

| 聚合 | 不变量 |
|---|---|
| `Order` | 金额 = Σ(明细单价 × 数量) + 运费；状态只能按状态机流转 |
| `OrderItem` | 数量 > 0；价格快照不可变 |
| `Payment` | 一笔订单可多次支付尝试，但最多一笔成功 |

```mermaid
stateDiagram-v2
  [*] --> CREATED: 下单
  CREATED --> STOCK_RESERVED: 库存预占成功
  CREATED --> CLOSED: 预占失败/超时
  STOCK_RESERVED --> PAYING: 发起支付
  PAYING --> PAID: 支付成功事件
  PAYING --> CLOSED: 支付超时
  PAID --> FULFILLING: 扣减库存成功
  FULFILLING --> COMPLETED: 发货完成
  PAID --> REFUNDING: 发起退款
  REFUNDING --> CLOSED: 退款完成
```

**状态机约束**：所有流转必须经 `Order.transition(event)` 单入口，禁止 service 直接 `setStatus`；每次流转写入 `order_status_log` 并发布事件。

---

## 3. REST API 契约规范

### 3.1 通用约定

| 项 | 规范 |
|---|---|
| 版本 | 路径版本 `/api/v1`，破坏性变更升 `/v2` |
| 命名 | 资源复数、kebab-case：`/order-items`、`/payment-methods` |
| 方法语义 | GET 查询、POST 创建、PUT 全量替换、PATCH 局部更新、DELETE 删除 |
| 状态码 | 200/201/202/204/400/401/403/404/409/422/429/500/503 |
| 分页 | `page`（从 1 开始）、`size`（≤100）、`sort=field,asc`；响应含 `page/size/total/totalPages` |
| 过滤 | 简单字段用 query，复杂条件用 POST `/search` |
| 幂等 | 写接口接受 `Idempotency-Key`（ULID），24h 内同键返回首次结果 |
| 时间 | ISO-8601 UTC；查询用 `from`/`to`（闭开区间） |
| 金额 | 整数分，字段名以 `Amount` 结尾，单位在文档注明 |
| ID | 字符串（雪花 ID 序列化），禁止数值 |
| 空值 | 显式 `null`，禁止用 `""` 表示缺失 |
| 枚举 | 大写下划线：`STOCK_RESERVED`；新增值不得改变既有语义 |
| 金额与数量 | 不使用浮点；数量为整数 |

### 3.2 统一响应结构

| 场景 | 结构 |
|---|---|
| 成功（单资源） | `{ "data": {...}, "requestId": "..." }` |
| 成功（列表） | `{ "data": [...], "page": 1, "size": 20, "total": 135, "requestId": "..." }` |
| 失败 | `{ "code": "ORD-1002", "message": "...", "details": [{field, reason}], "requestId": "...", "timestamp": "..." }` |

**错误体遵循 RFC 7807 语义**（`type/title/status/detail/instance` 可选映射），禁止返回 HTML 错误页或堆栈。

### 3.3 错误码分段

| 段 | 域 | 示例 | 含义 |
|---|---|---|---|
| 1000-1999 | 通用 | `COM-1001` | 参数校验失败 |
| 2000-2999 | identity | `IDN-2001` | 令牌过期 |
| 3000-3999 | catalog | `CAT-3001` | 商品不存在 |
| 4000-4999 | inventory | `INV-4001` | 库存不足 |
| 5000-5999 | order | `ORD-5001` | 订单状态不允许该操作 |
| 6000-6999 | payment | `PAY-6001` | 支付单已关闭 |
| 7000-7999 | cart | `CRT-7001` | 购物车条目超上限 |

**规则**：错误码一经发布不复用；HTTP 状态必须与错误语义匹配（库存不足 = 409，不是 500）。

### 3.4 幂等与并发控制

| 场景 | 机制 |
|---|---|
| 创建订单 | `Idempotency-Key` + 唯一索引 `(user_id, idempotency_key)` |
| 支付回调 | 渠道 `transactionId` 唯一索引 + 状态机幂等 |
| 库存扣减 | `UPDATE ... WHERE available >= n` + 版本号 |
| 更新资源 | `If-Match` / `version` 字段（乐观锁） |
| 重复消费 | 消费去重表 `(topic, partition, offset)` 或业务唯一键 |

### 3.5 契约先行流程

```mermaid
flowchart LR
  A["编写 OpenAPI/proto"] --> B["lint + 兼容性检查"]
  B --> C["生成 mock 与 SDK"]
  C --> D["前后端并行开发"]
  D --> E["契约测试（Provider/Consumer）"]
  E --> F["发布"]
```

| 环节 | 工具要求 | 门禁 |
|---|---|---|
| 规范 | OpenAPI 3.1，`operationId` 唯一，每个字段有 description 与 example | 缺 example 阻断 |
| 风格 | Spectral（命名、错误体、分页、版本） | error 级阻断 |
| 兼容 | `oasdiff` 对比主干，检测删除字段/收紧枚举/改类型 | 破坏性变更阻断 |
| Mock | Prism 生成，覆盖成功 + 4xx | 必须可启动 |
| SDK | 前端 TypeScript、后端 Java 由 CI 生成 | 禁止手写 DTO |

### 3.6 资源示例（下单）

```http
POST /api/v1/orders
Authorization: Bearer <jwt>
Idempotency-Key: 01J8Z3K6Q9WQ3M2T7V0N5B4C1X
Content-Type: application/json

{
  "items": [{ "skuId": "10001", "quantity": 2 }],
  "addressId": "90001",
  "couponId": null,
  "remark": ""
}
```

```json
// 201 Created
{
  "data": {
    "orderId": "1839201938472910336",
    "status": "CREATED",
    "payableAmount": 19900,
    "currency": "CNY",
    "expireAt": "2026-11-17T09:00:00.000Z"
  },
  "requestId": "01J8Z3K6Q9WQ3M2T7V0N5B4C1Y"
}
```

---

## 4. gRPC 契约规范

| 项 | 规范 |
|---|---|
| 文件组织 | `contracts/proto/{context}/v1/{context}.proto`，一个服务一个 proto |
| 包名 | `novashop.{context}.v1` |
| 命名 | Service `PascalCase`，方法动词开头；消息 `{Method}Request/Response` |
| 字段编号 | 一旦发布不复用；删除字段用 `reserved` |
| 兼容性 | 只加不改不删；枚举新增用 `_UNSPECIFIED = 0` |
| 错误模型 | `google.rpc.Status` + 业务错误码放 `details`（`ErrorInfo.reason`） |
| 超时 | 客户端必须设 deadline，服务端读取并传递剩余预算 |
| 元数据 | `x-request-id`、`traceparent`、`x-user-id`、`x-tenant-id` |
| 认证 | prod 启用 mTLS；dev 用明文 + 网络策略 |
| 反射 | 仅 dev 开启，prod 关闭 |

```proto
// 结构示意
service InventoryService {
  rpc ReserveStock(ReserveStockRequest) returns (ReserveStockResponse);
  rpc ReleaseStock(ReleaseStockRequest) returns (ReleaseStockResponse);
  rpc DeductStock(DeductStockRequest) returns (DeductStockResponse);
}

message ReserveStockRequest {
  string order_id = 1;              // 幂等键之一
  repeated StockItem items = 2;
  string idempotency_key = 3;
}
```

**同步/异步选择标准**

| 条件 | 选择 |
|---|---|
| 调用方需要立即结果且可失败 | 同步 gRPC |
| 结果可延迟、允许重试 | 异步事件 |
| 跨 3 个以上服务的长流程 | Saga（本地事务 + 事件/补偿） |
| 纯查询聚合 | BFF 并行调用 + 缓存 |

---

## 5. 事件契约规范

### 5.1 信封（CloudEvents 1.0 子集）

```json
{
  "specversion": "1.0",
  "id": "01J8Z3K6Q9WQ3M2T7V0N5B4C1Z",
  "source": "novashop.order",
  "type": "novashop.order.order.created.v1",
  "subject": "orders/1839201938472910336",
  "time": "2026-11-17T08:30:00.000Z",
  "datacontenttype": "application/json",
  "traceparent": "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
  "tenantid": "t-1001",
  "data": { "orderId": "...", "userId": "...", "amount": 19900, "items": [] }
}
```

| 字段 | 强制 | 规范 |
|---|---|---|
| `id` | ✅ | ULID，全局唯一，消费去重键 |
| `type` | ✅ | `novashop.{context}.{entity}.{event}.v{n}` |
| `source` | ✅ | 生产服务名 |
| `subject` | ✅ | 资源路径，便于按聚合查询 |
| `time` | ✅ | 事件发生时间（非发送时间） |
| `traceparent` | ✅ | 异步链路透传 |
| `tenantid` | 多租户服务 ✅ | — |
| `data` | ✅ | 仅含消费方所需字段，禁止整表序列化 |

### 5.2 Topic 规划

| Topic | 分区 | 副本 | 保留 | 键 | 说明 |
|---|---|---|---|---|---|
| `novashop.order.order.created.v1` | 12 | 3 | 7d | `orderId` | 保证同单有序 |
| `novashop.order.order.paid.v1` | 12 | 3 | 7d | `orderId` | — |
| `novashop.order.order.closed.v1` | 12 | 3 | 7d | `orderId` | 触发库存释放 |
| `novashop.payment.payment.succeeded.v1` | 12 | 3 | 7d | `orderId` | — |
| `novashop.inventory.stock.reserved.v1` | 12 | 3 | 7d | `orderId` | — |
| `novashop.catalog.product.changed.v1` | 6 | 3 | 3d | `productId` | 索引同步 |
| `novashop.catalog.product.changed.v1.dlq` | 6 | 3 | 14d | — | 死信 |

### 5.3 生产与消费规范

| 环节 | 规范 |
|---|---|
| 生产 | `acks=all`、`enable.idempotence=true`、`max.in.flight=5`；事务性 Outbox 投递 |
| Outbox | 业务表 + `outbox` 表同事务写入，投递器轮询/CDC 发送，发送成功标记 |
| 消费 | 手动提交 offset；处理成功后再提交；并发度 ≤ 分区数 |
| 幂等 | 去重表 `(consumer_group, event_id)` 或业务唯一键，TTL ≥ 7d |
| 重试 | 指数退避 1s/5s/30s，最多 3 次，之后进 DLQ |
| DLQ | 必须有人工重放工具与告警；重放需幂等 |
| 顺序 | 仅保证分区内有序；跨分区不假设顺序 |
| Schema | 注册中心（Protobuf/Avro），向后兼容；新增可选字段 |

### 5.4 事件版本与演进

| 变更 | 是否兼容 | 做法 |
|---|---|---|
| 新增可选字段 | ✅ | 消费者忽略未知字段 |
| 删除字段 | ❌ | 升 `v2`，双发一个周期 |
| 改字段类型 | ❌ | 新字段 + 迁移 |
| 改语义 | ❌ | 新事件类型，旧类型标记 deprecated |

---

## 6. 跨服务一致性

### 6.1 Saga（订单编排式）

```mermaid
sequenceDiagram
  participant O as order
  participant I as inventory
  participant C as catalog
  participant P as payment
  O->>C: 查询价格快照（只读）
  O->>O: 本地事务创建订单(CREATED) + outbox
  O->>I: ReserveStock(orderId, items)
  alt 预占成功
    I-->>O: reservationId
    O->>O: 状态 → STOCK_RESERVED
    O->>P: 创建支付单
  else 库存不足
    I-->>O: INV-4001
    O->>O: 状态 → CLOSED（无需补偿）
  end
  P-->>O: payment.succeeded（事件）
  O->>I: DeductStock(reservationId)
  O->>O: 状态 → PAID
```

| 步骤 | 补偿动作 | 补偿失败处理 |
|---|---|---|
| 预占库存 | 释放预占 | 重试 + 告警 + 定时对账 |
| 创建支付单 | 关闭支付单 | 幂等关闭 |
| 扣减库存 | 回补库存 | 人工介入 + 对账任务 |

**规则**

- 每个正向动作必须有幂等键与对应补偿动作。
- 补偿必须可重入；补偿失败进入"待人工"状态并告警。
- 超时未完成的 Saga 由定时任务推进或关闭（订单 30 分钟过期）。

### 6.2 一致性等级矩阵

| 数据 | 一致性要求 | 实现 |
|---|---|---|
| 订单金额、状态 | 强一致（单库内） | 本地事务 + 状态机 |
| 库存扣减 | 强一致（单行） | 条件更新 + 版本号 |
| 订单 ↔ 支付状态 | 最终一致 | 事件 + 主动查询兜底 |
| 商品 → 搜索索引 | 最终一致（秒级） | CDC + 幂等 upsert |
| 购物车 | 最终一致（可丢失） | Redis + 定期落库 |
| 通知 | 至少一次 | Kafka + 重试 + DLQ |
| 统计报表 | 最终一致（分钟级） | Kafka → ClickHouse |

### 6.3 对账

| 对账项 | 频率 | 处理 |
|---|---|---|
| 支付单 vs 渠道流水 | 每 5 分钟增量，每日全量 | 差异单进入人工队列 |
| 订单状态 vs 支付事件 | 每小时 | 自动修复 + 告警 |
| 库存预占 vs 订单 | 每小时 | 释放孤儿预占 |
| Outbox 未投递 | 每分钟 | 重投，超过阈值告警 |

---

## 7. 横切规范

| 关注点 | 规范 |
|---|---|
| 认证上下文 | 从 `X-User-Id`/`X-Tenant-Id` 读取，封装为 `RequestContext`，禁止从请求体取用户 ID |
| 授权 | 服务内二次校验资源归属（`resource.ownerId == currentUserId`） |
| 多租户 | 所有查询强制带 `tenant_id`；DB 行级安全或应用层强制拼接 |
| 审计 | 写操作记录 `who/when/what/before/after`，异步写审计表 |
| 日志 | 结构化 JSON，必含 `trace_id`、`request_id`、`user_id`（哈希）、`tenant_id`、`service`、`version` |
| 缓存 | 只缓存可重建数据；写后失效而非更新 |
| 时间 | 注入 `Clock`，禁止 `System.currentTimeMillis()` 散落 |
| ID | 统一 `IdGenerator`，禁止数据库自增暴露给外部 |

---

## 8. 服务模板（新建服务必须包含）

| 项 | 内容 |
|---|---|
| 构建 | 多阶段 Dockerfile，非 root，镜像 < 200MB，含 HEALTHCHECK |
| 配置 | `application.yaml` + 环境变量覆盖 + Nacos 共享配置 |
| 健康 | 三探针端点，readiness 含依赖检查 |
| 指标 | `/actuator/prometheus` 暴露 RED 指标 + 业务指标 |
| 日志 | logback JSON encoder，敏感字段脱敏 |
| 追踪 | OTel agent 或 SDK，Kafka header 注入 |
| 契约 | `contracts/` 目录 + CI 校验 |
| 测试 | 单测 ≥ 70% 行覆盖；集成测试用 Testcontainers；契约测试 |
| 部署 | Helm values 片段 + PDB + HPA + NetworkPolicy |
| 文档 | README（职责、依赖、SLO、Runbook 链接） |

---

## 9. 契约评审清单

- [ ] 资源命名与 HTTP 方法语义正确，无动词化 URI
- [ ] 每个写接口都有幂等方案
- [ ] 错误码已登记且不与既有冲突
- [ ] 分页/排序/过滤参数符合统一约定
- [ ] OpenAPI 有 example，且通过 Spectral
- [ ] 兼容性检查无破坏性变更，或已升版本
- [ ] 事件含 `id/type/source/time/traceparent`，且消费者已确认字段
- [ ] 新增同步依赖已补超时/重试/降级（03 的超时预算表）
- [ ] 数据所有权未越界（未直接读写他域表）
- [ ] 契约测试通过，mock 可供前端使用
