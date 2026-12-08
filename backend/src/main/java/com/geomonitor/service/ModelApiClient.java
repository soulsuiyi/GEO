package com.geomonitor.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 通过服务端配置调用模型，只把问题正文发送给模型平台。 */
@Component
@Profile("mysql")
final class ModelApiClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper json;
    private final Environment environment;

    ModelApiClient(ObjectMapper json, Environment environment) {
        this.json = json;
        this.environment = environment;
    }

    boolean supports(String code) {
        return "DEEPSEEK".equals(code) || "QWEN".equals(code);
    }

    Sample collect(String code, String question) {
        boolean deepSeek = "DEEPSEEK".equals(code);
        String prefix = deepSeek ? "DEEPSEEK" : "DASHSCOPE";
        String key = environment.getProperty(prefix + "_API_KEY", "").strip();
        if (key.isEmpty()) return Sample.failed("API_KEY_MISSING");
        String endpoint = environment.getProperty(prefix + "_API_ENDPOINT", deepSeek
                ? "https://api.deepseek.com/chat/completions"
                : "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions");
        String model = environment.getProperty(prefix + "_MODEL", deepSeek ? "deepseek-flash" : "qwen-plus");
        try {
            URI uri = URI.create(endpoint);
            boolean local = "127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null
                    || (!"https".equals(uri.getScheme()) && !(local && "http".equals(uri.getScheme())))) {
                return Sample.failed("API_ENDPOINT_INVALID");
            }
            var body = Map.of("model", model, "stream", false, "messages",
                    List.of(Map.of("role", "user", "content", question)));
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return Sample.failed("API_HTTP_" + response.statusCode());
            JsonNode payload = json.readTree(response.body());
            if (payload == null) return Sample.failed("API_EMPTY_ANSWER");
            JsonNode message = payload.path("choices").path(0).path("message");
            String answer = message.path("content").asText("");
            if (answer.isBlank()) return Sample.failed("API_EMPTY_ANSWER");
            String returnedModel = payload.path("model").asText(model);
            return new Sample(answer, returnedModel.substring(0, Math.min(100, returnedModel.length())),
                    citations(payload, message), null);
        } catch (java.net.http.HttpTimeoutException timeout) {
            return Sample.failed("API_TIMEOUT");
        } catch (IOException failure) {
            return Sample.failed("API_RESPONSE_ERROR");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Sample.failed("API_INTERRUPTED");
        } catch (IllegalArgumentException invalid) {
            return Sample.failed("API_CONFIGURATION_INVALID");
        }
    }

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

    record Citation(String url, String snippet) {}
    record Sample(String answer, String model, List<Citation> citations, String failure) {
        static Sample failed(String failure) {
            return new Sample(null, null, List.of(), failure);
        }
    }
}
