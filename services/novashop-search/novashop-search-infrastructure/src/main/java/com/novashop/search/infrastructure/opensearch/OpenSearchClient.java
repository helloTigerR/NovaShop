package com.novashop.search.infrastructure.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 轻量 OpenSearch REST 客户端（JDK HttpClient，无第三方 SDK 依赖）。
 * <p>
 * 契约约束（search.yaml）：单次查询 timeout 250ms，不重试；
 * 超时/异常由调用方转为降级结果，不在此处做重试放大。
 */
@Slf4j
@Component
public class OpenSearchClient {

    private final String baseUrl;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OpenSearchClient(@Value("${novashop.opensearch.host:opensearch}") String host,
                            @Value("${novashop.opensearch.port:9200}") int port,
                            ObjectMapper objectMapper) {
        this.baseUrl = "http://" + host + ":" + port;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(1000))
                .build();
    }

    public boolean indexExists(String index) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/" + index))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(Duration.ofMillis(1500))
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) {
            log.warn("opensearch indexExists failed: index={} reason={}", index, e.getMessage());
            return false;
        }
    }

    public void createIndex(String index, String mappingJson) {
        put("/" + index, mappingJson, 5000);
    }

    /** 外部版本号写入：旧版本会被引擎以 409 拒绝，实现幂等与乱序丢弃。 */
    public int indexDocument(String index, String id, String body, long externalVersion) {
        return put("/" + index + "/_doc/" + id + "?version_type=external&version=" + externalVersion,
                body, 2000);
    }

    public int deleteDocument(String index, String id) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/" + index + "/_doc/" + id))
                    .DELETE()
                    .timeout(Duration.ofMillis(2000))
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString()).statusCode();
        } catch (Exception e) {
            throw new IllegalStateException("OpenSearch 删除文档失败: " + id, e);
        }
    }

    public JsonNode search(String index, String queryJson) {
        String response = post("/" + index + "/_search", queryJson, 250);
        try {
            return objectMapper.readTree(response);
        } catch (Exception e) {
            throw new IllegalStateException("OpenSearch 响应解析失败", e);
        }
    }

    private int put(String path, String body, int timeoutMillis) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .PUT(HttpRequest.BodyPublishers.ofString(body))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofMillis(timeoutMillis))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                log.warn("opensearch PUT {} -> {} body={}", path, response.statusCode(), response.body());
            }
            return response.statusCode();
        } catch (Exception e) {
            throw new IllegalStateException("OpenSearch PUT 失败: " + path, e);
        }
    }

    private String post(String path, String body, int timeoutMillis) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofMillis(timeoutMillis))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("OpenSearch 查询失败 HTTP " + response.statusCode()
                        + ": " + response.body());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OpenSearch 查询被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("OpenSearch 查询异常: " + e.getMessage(), e);
        }
    }
}
