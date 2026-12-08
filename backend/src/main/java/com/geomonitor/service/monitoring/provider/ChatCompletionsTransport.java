package com.geomonitor.service.monitoring.provider;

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
import com.geomonitor.service.monitoring.provider.PlatformClient.Citation;
import com.geomonitor.service.monitoring.provider.PlatformClient.Response;

/** 通过服务端配置调用模型，只把问题正文发送给模型平台。 */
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

    Response collect(String prefix, String defaultEndpoint, String defaultModel, String question) {
        String key = environment.getProperty(prefix + "_API_KEY", "").strip();
        if (key.isEmpty()) return Response.failed("API_KEY_MISSING");
        String endpoint = environment.getProperty(prefix + "_API_ENDPOINT", defaultEndpoint);
        String model = environment.getProperty(prefix + "_MODEL", defaultModel);
        try {
            URI uri = URI.create(endpoint);
            boolean local = "127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null
                    || (!"https".equals(uri.getScheme()) && !(local && "http".equals(uri.getScheme())))) {
                return Response.failed("API_ENDPOINT_INVALID");
            }
            var body = Map.of("model", model, "stream", false, "messages",
                    List.of(Map.of("role", "user", "content", question)));
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return Response.failed("API_HTTP_" + response.statusCode());
            JsonNode payload = json.readTree(response.body());
            if (payload == null) return Response.failed("API_EMPTY_ANSWER");
            JsonNode message = payload.path("choices").path(0).path("message");
            String answer = message.path("content").asText("");
            if (answer.isBlank()) return Response.failed("API_EMPTY_ANSWER");
            String returnedModel = payload.path("model").asText(model);
            return new Response(answer, returnedModel.substring(0, Math.min(100, returnedModel.length())),
                    citations(payload, message), null);
        } catch (java.net.http.HttpTimeoutException timeout) {
            return Response.failed("API_TIMEOUT");
        } catch (IOException failure) {
            return Response.failed("API_RESPONSE_ERROR");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Response.failed("API_INTERRUPTED");
        } catch (IllegalArgumentException invalid) {
            return Response.failed("API_CONFIGURATION_INVALID");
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
}
