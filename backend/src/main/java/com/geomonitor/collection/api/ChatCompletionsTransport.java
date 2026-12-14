package com.geomonitor.collection.api;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.collection.api.PlatformClient.Citation;
import com.geomonitor.collection.api.PlatformClient.Response;

/** 通过服务端配置调用兼容接口。采集仅发送问题正文，核验使用独立配置和授权输入。 */
@Component
@Profile("mysql")
final class ChatCompletionsTransport {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper json;
    private final Environment environment;

    ChatCompletionsTransport(ObjectMapper json, Environment environment) {
        this.json = json;
        this.environment = environment;
    }

    /**
     * 读取适配器指定前缀的服务端配置，发起一次兼容接口调用。
     * 失败时返回任务可记录的编码，避免将供应商响应正文和凭据带入失败记录。
     *
     * @param prefix 环境变量前缀，后接 API_KEY、API_ENDPOINT 或 MODEL
     * @param defaultEndpoint 适配器提供的默认端点
     * @param defaultModel 适配器提供的默认模型名
     * @param question 发送给模型的题目正文
     * @param channelKey 渠道配置密钥，未存配置时为空引用
     * @param channelTimeoutMs 当前调用的超时毫秒数，留空继承服务端配置
     * @param modelOverride 核验指定的模型名称，留空使用采集模型
     * @return 回答及供应商返回的引用，或标准化的失败编码
     */
    Response collect(String prefix, String defaultEndpoint, String defaultModel, String question, String channelKey, Integer channelTimeoutMs,
                     String modelOverride) {
        String key = channelKey == null ? environment.getProperty(prefix + "_API_KEY", "").strip() : channelKey;
        if (key.isEmpty()) return Response.failed("API_KEY_MISSING");
        String endpoint = environment.getProperty(prefix + "_API_ENDPOINT", defaultEndpoint);
        String model = modelOverride != null ? modelOverride : environment.getProperty(prefix + "_MODEL", defaultModel);
        try {
            URI uri = URI.create(endpoint);
            // 本地接口替身可用 HTTP，其他端点要求 HTTPS。
            boolean local = "127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null
                    || (!"https".equals(uri.getScheme()) && !(local && "http".equals(uri.getScheme())))) {
                return Response.failed("API_ENDPOINT_INVALID");
            }
            var body = Map.of("model", model, "stream", false, "messages",
                    List.of(Map.of("role", "user", "content", question)));
            int timeoutMs = Math.max(100, Math.min(15_000, channelTimeoutMs != null
                    ? channelTimeoutMs : environment.getProperty("geo.api.timeout-ms", Integer.class, 15_000)));
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(timeoutMs))
                    .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            var pending = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> response;
            try {
                response = pending.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException timeout) {
                pending.cancel(true);
                return Response.failed("API_TIMEOUT");
            } catch (InterruptedException interrupted) {
                pending.cancel(true);
                throw interrupted;
            }
            if (response.statusCode() != 200) {
                Long retryAfter = response.headers().firstValue("Retry-After").map(ChatCompletionsTransport::retryAfter).orElse(null);
                return new Response(null, null, List.of(), "API_HTTP_" + response.statusCode(), retryAfter);
            }
            JsonNode payload = json.readTree(response.body());
            if (payload == null) return Response.failed("API_EMPTY_ANSWER");
            JsonNode message = payload.path("choices").path(0).path("message");
            String answer = message.path("content").asText("");
            if (answer.isBlank()) return Response.failed("API_EMPTY_ANSWER");
            String returnedModel = payload.path("model").asText(model);
            return new Response(answer, returnedModel.substring(0, Math.min(100, returnedModel.length())),
                    ModelAnswerCitations.merge(answer, citations(payload, message)), null);
        } catch (ExecutionException failure) {
            return Response.failed(failure.getCause() instanceof java.net.http.HttpTimeoutException
                    ? "API_TIMEOUT" : "API_NETWORK_ERROR");
        } catch (JsonProcessingException failure) {
            return Response.failed("API_RESPONSE_ERROR");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Response.failed("API_INTERRUPTED");
        } catch (IllegalArgumentException invalid) {
            return Response.failed("API_CONFIGURATION_INVALID");
        }
    }

    private static Long retryAfter(String value) {
        try {
            return Math.max(0, Long.parseLong(value.strip()));
        } catch (NumberFormatException ignored) {
            try {
                return Math.max(0, Duration.between(ZonedDateTime.now(),
                        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)).toSeconds() + 1);
            } catch (DateTimeParseException invalid) {
                return null;
            }
        }
    }

    /** 从平台明确返回的引用字段取证，按 URL 去重并保留出现顺序。 */
    private static List<Citation> citations(JsonNode payload, JsonNode message) {
        var found = new LinkedHashMap<String, Citation>();
        for (JsonNode list : List.of(payload.path("citations"), message.path("annotations"))) {
            if (!list.isArray()) continue;
            for (JsonNode entry : list) {
                JsonNode citation = entry.has("url_citation") ? entry.path("url_citation") : entry;
                String url = citation.isTextual() ? citation.asText() : citation.path("url").asText("");
                if (url.length() <= 2048 && (url.startsWith("https://") || url.startsWith("http://"))) {
                    String snippet = citation.path("snippet").asText(null);
                    if (snippet != null && snippet.length() > 4000) snippet = snippet.substring(0, 4000);
                    found.putIfAbsent(url, new Citation(url, snippet));
                }
            }
        }
        return found.values().stream().limit(30).toList();
    }
}
