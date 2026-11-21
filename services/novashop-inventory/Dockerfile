# 多阶段构建：Maven 构建 → JRE 运行时
# 符合 docs/04 §3.4：非 root、<200MB、JVM 内存上限
# 构建阶段
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# 先拷贝 POM 利用 Docker 层缓存
COPY pom.xml ./
COPY novashop-common/pom.xml ./novashop-common/pom.xml
COPY novashop-inventory/pom.xml ./novashop-inventory/pom.xml
COPY novashop-inventory/novashop-inventory-api/pom.xml ./novashop-inventory/novashop-inventory-api/pom.xml
COPY novashop-inventory/novashop-inventory-domain/pom.xml ./novashop-inventory/novashop-inventory-domain/pom.xml
COPY novashop-inventory/novashop-inventory-application/pom.xml ./novashop-inventory/novashop-inventory-application/pom.xml
COPY novashop-inventory/novashop-inventory-infrastructure/pom.xml ./novashop-inventory/novashop-inventory-infrastructure/pom.xml
COPY novashop-inventory/novashop-inventory-bootstrap/pom.xml ./novashop-inventory/novashop-inventory-bootstrap/pom.xml

RUN mvn dependency:go-offline -B -q || true

# 拷贝源码并构建
COPY novashop-common ./novashop-common
COPY novashop-inventory ./novashop-inventory
RUN mvn clean package -DskipTests -pl novashop-inventory/novashop-inventory-bootstrap -am -B -q

# 运行阶段
FROM eclipse-temurin:21-jre-alpine
LABEL maintainer="novashop"

# 非 root 用户
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app

COPY --from=build /workspace/novashop-inventory/novashop-inventory-bootstrap/target/novashop-inventory.jar /app/app.jar

USER app

# JVM 参数：限制堆内存，开启 GC 日志
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENV SPRING_PROFILES_ACTIVE=docker

EXPOSE 8086

# 健康检查
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=20 \
  CMD wget -qO- http://localhost:8086/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
