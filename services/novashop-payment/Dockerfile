# 多阶段构建：Maven 构建 → JRE 运行时
# 符合 docs/04 §3.4：非 root、<200MB、JVM 内存上限
# 构建阶段
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# 构建上下文为仓库根：同时提供服务 reactor 与 contracts/proto（grpc-contracts 依赖）。
# 用 -pl ... -am 只构建目标服务及其依赖模块；m2 缓存跨镜像复用加速。
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -f services/pom.xml -pl novashop-payment/novashop-payment-bootstrap -am -DskipTests -B -q clean package

# 运行阶段
FROM eclipse-temurin:21-jre-alpine
LABEL maintainer="novashop"

# 非 root 用户
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app

COPY --from=build /workspace/services/novashop-payment/novashop-payment-bootstrap/target/novashop-payment.jar /app/app.jar

USER app

# JVM 参数：限制堆内存，开启 GC 日志
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENV SPRING_PROFILES_ACTIVE=docker

EXPOSE 8087

# 健康检查
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=20 \
  CMD wget -qO- http://localhost:8087/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
