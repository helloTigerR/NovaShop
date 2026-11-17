# NovaShop 契约目录（contracts/）

> 本目录是 NovaShop 的**单一契约事实来源**。任何跨服务接口变更，先改本目录契约，再改实现。
> 契约规范见 [docs/05-业务服务与API契约规范.md](../docs/05-业务服务与API契约规范.md)。

本目录包含三类契约：

| 类型 | 目录 | 规范 | 校验工具 |
|---|---|---|---|
| REST API | [`openapi/`](./openapi/) | OpenAPI 3.1 | Spectral + oasdiff + Prism |
| 内部 gRPC | [`proto/`](./proto/) | proto3，包 `novashop.{context}.v1` | buf lint + buf breaking |
| 领域事件 | [`events/`](./events/) | CloudEvents 1.0 + JSON Schema | JSON Schema 校验 + Schema Registry |

---

## 1. 目录结构

```
contracts/
├── openapi/                    # REST API 契约
│   ├── _common.yaml            # 公共组件：错误体/分页/统一响应/安全方案
│   ├── identity.yaml           # 注册/登录/令牌/用户
│   ├── catalog.yaml            # 商品/类目
│   ├── search.yaml             # 搜索
│   ├── cart.yaml               # 购物车
│   ├── order.yaml              # 订单
│   ├── payment.yaml            # 支付单/回调/退款
│   └── bff-web.yaml            # 前端聚合层
├── proto/                      # gRPC 契约（内部服务间）
│   ├── common/v1/common.proto  # 公共类型：Money/Address/分页/ErrorInfo
│   ├── identity/v1/identity.proto
│   ├── catalog/v1/catalog.proto
│   ├── inventory/v1/inventory.proto
│   ├── order/v1/order.proto
│   └── payment/v1/payment.proto
└── events/                     # 领域事件契约（CloudEvents 1.0）
    ├── schemas/                # JSON Schema
    │   ├── envelope.json       # 统一信封
    │   └── *.v1.json           # 各事件 data 结构
    └── examples/               # 事件报文示例
```

---

## 2. REST API 契约索引

| 服务 | OpenAPI 文件 | 前缀 | 主要端点 |
|---|---|---|---|
| identity | [`identity.yaml`](./openapi/identity.yaml) | `/api/v1/auth/*`、`/api/v1/users/*` | 注册、登录、刷新令牌、登出、用户信息 |
| catalog | [`catalog.yaml`](./openapi/catalog.yaml) | `/api/v1/products/*`、`/api/v1/categories/*` | 商品 CRUD、类目树 |
| search | [`search.yaml`](./openapi/search.yaml) | `/api/v1/search` | 商品搜索（含降级标记） |
| cart | [`cart.yaml`](./openapi/cart.yaml) | `/api/v1/cart/*` | 购物车增删改查、批量选中 |
| order | [`order.yaml`](./openapi/order.yaml) | `/api/v1/orders/*` | 创建订单、订单列表/详情、取消、发起支付 |
| payment | [`payment.yaml`](./openapi/payment.yaml) | `/api/v1/payments/*` | 支付单查询、渠道回调、退款、对账 |
| bff-web | [`bff-web.yaml`](./openapi/bff-web.yaml) | `/api/v1/*`（聚合） | 首页、商品详情(含库存)、购物车(聚合)、结算预览、订单详情(含支付) |

**统一约定**（详见 `_common.yaml` 与 05 §3）：

- 路径版本 `/api/v1`，破坏性变更升 `/v2`
- 成功响应：`{ data, requestId }` / `{ data, page, size, total, requestId }`
- 错误响应：`{ code, message, details, requestId, timestamp }`（RFC 7807 语义）
- 分页：`page`(从1)、`size`(≤100)、`sort=field,asc`
- 幂等：写接口 `Idempotency-Key`（ULID），24h 去重
- 金额：整数分，字段名以 `Amount` 结尾
- ID：字符串（雪花 ID 序列化），禁止数值

**错误码分段**：

| 段 | 域 | 前缀 |
|---|---|---|
| 1000-1999 | 通用 | `COM-` |
| 2000-2999 | identity | `IDN-` |
| 3000-3999 | catalog | `CAT-` |
| 4000-4999 | inventory | `INV-` |
| 5000-5999 | order | `ORD-` |
| 6000-6999 | payment | `PAY-` |
| 7000-7999 | cart | `CRT-` |

---

## 3. gRPC 契约索引

| 服务 | proto 文件 | 主要方法 | 调用方 |
|---|---|---|---|
| IdentityService | [`identity/v1/identity.proto`](./proto/identity/v1/identity.proto) | `BatchGetUsers`、`VerifyToken` | BFF、网关 |
| CatalogService | [`catalog/v1/catalog.proto`](./proto/catalog/v1/catalog.proto) | `BatchGetSkuPrice`、`GetProduct`、`BatchGetProductSummary`、`ListCategories` | order（取价）、BFF |
| InventoryService | [`inventory/v1/inventory.proto`](./proto/inventory/v1/inventory.proto) | `ReserveStock`、`ReleaseStock`、`DeductStock`、`GetAvailableStock`、`GetReservation` | order（Saga）、BFF |
| OrderService | [`order/v1/order.proto`](./proto/order/v1/order.proto) | `CreateOrder`、`GetOrder`、`ListOrders`、`CancelOrder` | BFF |
| PaymentService | [`payment/v1/payment.proto`](./proto/payment/v1/payment.proto) | `CreatePayment`、`GetPayment`、`ClosePayment` | order（建支付单）、BFF |

**proto 约定**（详见 05 §4）：

- 包名 `novashop.{context}.v1`，一个服务一个 proto
- 枚举首值 `*_UNSPECIFIED = 0`
- 字段编号一经发布不复用，删除字段用 `reserved`
- 错误模型：`google.rpc.Status` + 业务码放 `details`（`common.v1.ErrorInfo.reason`）
- 元数据透传：`x-request-id`、`traceparent`、`x-user-id`、`x-tenant-id`
- 客户端必须设 deadline

**超时预算**（详见 03 §3.2）：

| 调用 | deadline | 重试 |
|---|---|---|
| bff → order | 3s | 0 |
| order → inventory | 0.3s | 0 |
| order → catalog | 0.15s | 1 |

---

## 4. 事件契约索引

所有事件遵循 [CloudEvents 1.0 信封](./events/schemas/envelope.json)。
事件类型命名：`novashop.{context}.{entity}.{event}.v{n}`。

| 事件 type | Schema | 生产方 | 消费方 | Topic | 分区/副本 | 键 |
|---|---|---|---|---|---|---|
| `novashop.order.order.created.v1` | [schema](./events/schemas/order.order.created.v1.json) | order | payment、notification | `novashop.order.order.created.v1` | 12/3 | orderId |
| `novashop.order.order.paid.v1` | [schema](./events/schemas/order.order.paid.v1.json) | order | notification | `novashop.order.order.paid.v1` | 12/3 | orderId |
| `novashop.order.order.closed.v1` | [schema](./events/schemas/order.order.closed.v1.json) | order | inventory、payment | `novashop.order.order.closed.v1` | 12/3 | orderId |
| `novashop.payment.payment.succeeded.v1` | [schema](./events/schemas/payment.payment.succeeded.v1.json) | payment | order、notification | `novashop.payment.payment.succeeded.v1` | 12/3 | orderId |
| `novashop.payment.payment.failed.v1` | [schema](./events/schemas/payment.payment.failed.v1.json) | payment | order | `novashop.payment.payment.failed.v1` | 12/3 | orderId |
| `novashop.inventory.stock.reserved.v1` | [schema](./events/schemas/inventory.stock.reserved.v1.json) | inventory | analytics | `novashop.inventory.stock.reserved.v1` | 12/3 | orderId |
| `novashop.inventory.stock.released.v1` | [schema](./events/schemas/inventory.stock.released.v1.json) | inventory | analytics | `novashop.inventory.stock.released.v1` | 12/3 | orderId |
| `novashop.inventory.stock.deducted.v1` | [schema](./events/schemas/inventory.stock.deducted.v1.json) | inventory | analytics | `novashop.inventory.stock.deducted.v1` | 12/3 | orderId |
| `novashop.catalog.product.changed.v1` | [schema](./events/schemas/catalog.product.changed.v1.json) | catalog | search | `novashop.catalog.product.changed.v1` | 6/3 | productId |
| `novashop.identity.user.registered.v1` | [schema](./events/schemas/identity.user.registered.v1.json) | identity | notification | `novashop.identity.user.registered.v1` | 6/3 | userId |

**生产/消费规范**（详见 05 §5.3）：

- 生产：`acks=all`、`enable.idempotence=true`、`max.in.flight=5`；事务性 Outbox 投递
- 消费：手动提交 offset；处理成功后再提交；并发度 ≤ 分区数
- 幂等：去重表 `(consumer_group, event_id)`，TTL ≥ 7d
- 重试：指数退避 1s/5s/30s，最多 3 次，之后进 DLQ
- 版本演进：新增可选字段兼容；删字段/改类型/改语义需升 v2

---

## 5. 契约评审门禁

CI 必须执行以下校验（详见 05 §3.5、§9）：

| 环节 | 命令 | 阻断条件 |
|---|---|---|
| OpenAPI lint | `spectral lint openapi/*.yaml` | error 级 |
| OpenAPI 兼容 | `oasdiff breaking <main> <pr>` | 破坏性变更 |
| OpenAPI example | 自定义脚本 | 缺 example |
| proto lint | `buf lint proto/` | error 级 |
| proto 兼容 | `buf breaking --against <main>` | 破坏性变更 |
| 事件 schema | JSON Schema 校验 examples | 校验失败 |
| 契约测试 | Provider/Consumer Pact | 测试失败 |
