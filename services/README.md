# NovaShop 服务层

Java 21 + Spring Boot 3.3.x 微服务工程，采用 DDD 分层 + 契约先行。

## 目录结构

```
services/
├── pom.xml                          # 父 POM：统一依赖版本与插件（单一 Maven 入口）
├── novashop-common/                 # 公共库（ID、时间、上下文、统一响应/异常、审计）
├── novashop-order/                  # 订单服务（模板）
├── novashop-identity/               # 认证与用户服务
├── novashop-catalog/                # 商品目录服务
├── novashop-search/                 # 商品检索服务
├── novashop-cart/                   # 购物车服务
├── novashop-inventory/              # 库存服务（内部 gRPC）
├── novashop-payment/                # 支付服务
├── novashop-notification/           # 通知服务（事件消费）
└── novashop-bff-web/                # Web 聚合层（BFF）
```

每个服务同构五模块（以 order 为例）：

```
novashop-order/
├── pom.xml                      # 服务聚合 POM
├── novashop-order-api/          # API 层：DTO、请求/响应模型
├── novashop-order-domain/       # 领域层：聚合根、值对象、仓储接口（禁止 Spring 注解）
├── novashop-order-application/  # 应用层：命令/查询处理器、Saga 编排
├── novashop-order-infrastructure/ # 基础设施层：JPA/MyBatis、Kafka、Redis、gRPC 实现
└── novashop-order-bootstrap/    # 启动层：Spring Boot 入口、配置、Bean 装配（唯一可部署）
```

## 分层依赖方向（docs/05 §2.2）

```
bootstrap → application → domain
bootstrap → infrastructure → domain
api 独立（被 application / bootstrap 引用）
```

`domain` 层不得出现 `@Autowired` / `@Transactional` / `@Entity`，可脱离 Spring 单测。

## 服务清单与本地端口分配

> 容器内统一监听 8080（http）/ 9090（gRPC）/ 8081（management，见 docs/04）。
> 下表为**本地开发**各服务的 `server.port`，避免同时启动时端口冲突；prod 由 K8s Service 抽象。

| 服务 | 本地端口 | 类型 | 主要契约 |
|---|---|---|---|
| bff-web | 8080 | REST 聚合 | `contracts/openapi/bff-web.yaml` |
| order | 8081 | REST + gRPC | `contracts/openapi/order.yaml` |
| identity | 8082 | REST + gRPC | `contracts/openapi/identity.yaml` |
| catalog | 8083 | REST + gRPC | `contracts/openapi/catalog.yaml` |
| search | 8084 | REST | `contracts/openapi/search.yaml` |
| cart | 8085 | REST | `contracts/openapi/cart.yaml` |
| inventory | 8086 | 内部 gRPC | `contracts/proto/inventory/v1/inventory.proto` |
| payment | 8087 | REST + gRPC | `contracts/openapi/payment.yaml` |
| notification | 8088 | 事件消费 | `contracts/events/schemas/*.json` |

各服务 `application.yml` 中 `novashop.snowflake.worker-id` 本地固定为 1–9，prod 由 K8s Downward API 注入 pod ordinal。

## 本地构建与运行

前置：JDK 21 + Maven 3.9+

```bash
# 编译
mvn clean install -DskipTests

# 启动 order 服务（local profile，内存仓储，不依赖 PG/Redis/Kafka）
cd novashop-order/novashop-order-bootstrap
mvn spring-boot:run -Dspring-boot.run.profiles=local

# 健康检查
curl http://localhost:8081/actuator/health/readiness

# 下单
curl -X POST http://localhost:8081/api/v1/orders \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: test-001" \
  -d '{"items":[{"skuId":"SKU001","quantity":2}],"addressId":"ADDR001"}'
```

## 契约对齐

所有 DTO 与事件结构对齐 `contracts/` 目录：
- REST DTO ↔ `contracts/openapi/order.yaml`
- gRPC 消息 ↔ `contracts/proto/order/v1/order.proto`
- 事件 payload ↔ `contracts/events/schemas/order.*.json`
