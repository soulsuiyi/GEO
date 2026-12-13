package com.geomonitor.collection.strategy;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.geomonitor.collection.api.PlatformClient;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;
import com.geomonitor.platform.service.ChannelApiKeyService;

import static com.geomonitor.common.constants.MonitoringConstants.API_MODE;
import static com.geomonitor.common.constants.MonitoringConstants.API_RULE_VERSION;

/** 真实 API 采集，按平台编码调用已注册的供应商适配器。 */
@Component
@Profile("mysql")
@Order(0)
final class ApiCollectionStrategy implements CollectionStrategy {
    /** 小样本 API 联调的单批题量上限。 */
    private static final int MAX_QUESTIONS = 10;
    private static final Set<String> RETRYABLE = Set.of("API_TIMEOUT", "API_NETWORK_ERROR", "API_HTTP_408",
            "API_HTTP_429", "API_HTTP_500", "API_HTTP_502", "API_HTTP_503", "API_HTTP_504");
    private final Map<String, PlatformClient> clients;
    private final ChannelApiKeyService keys;
    private final boolean enabled;
    private final int retries;

    ApiCollectionStrategy(List<PlatformClient> clients, ChannelApiKeyService keys, @Value("${GEO_REAL_API_ENABLED:false}") boolean enabled,
                          @Value("${GEO_API_RETRIES:1}") int retries) {
        // 实现编码是唯一的路由键，重复注册会在启动时暴露配置错误。
        this.clients = clients.stream().collect(Collectors.toUnmodifiableMap(PlatformClient::adapterCode, Function.identity()));
        this.keys = keys;
        this.enabled = enabled;
        this.retries = Math.max(0, Math.min(3, retries));
    }

    @Override
    public String mode() { return API_MODE; }

    @Override
    public boolean enabled() { return enabled; }

    @Override
    public String ruleVersion() { return API_RULE_VERSION; }

    @Override
    public boolean external() { return true; }

    @Override
    public boolean supports(MonitoringChannelRow channel) {
        return "API".equals(channel.layer()) && channel.adapterCode() != null
                && clients.containsKey(channel.adapterCode());
    }

    @Override
    public int maxQuestions() { return MAX_QUESTIONS; }

    @Override
    public int defaultQuestionLimit(int available) { return 1; }

    @Override
    public CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts) {
        return collect(channel, question, facts, () -> null);
    }

    @Override
    public CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question,
                                    List<MonitoringFactRow> facts, Supplier<String> stopReason) {
        var attempts = new ArrayList<CollectionSample.Attempt>();
        var client = clients.get(channel.adapterCode());
        for (int retry = 0; ; retry++) {
            String stopped = stopReason.get();
            if (stopped != null) {
                return new CollectionSample(null, null, List.of(), stopped, null, attempts);
            }
            var started = LocalDateTime.now(BusinessTime.OFFSET);
            PlatformClient.Response response;
            try {
                String key = keys.resolve(channel.id(), channel.adapterCode());
                response = "".equals(key) ? PlatformClient.Response.failed("API_KEY_MISSING")
                        : client.collect(question.questionText(), key);
            } catch (IllegalStateException unavailable) {
                response = PlatformClient.Response.failed("API_CONFIGURATION_INVALID");
            }
            attempts.add(new CollectionSample.Attempt(started, LocalDateTime.now(BusinessTime.OFFSET), response.failure()));
            if (response.failure() == null || !RETRYABLE.contains(response.failure()) || retry >= retries
                    || (response.retryAfterSeconds() != null && response.retryAfterSeconds() > 3)) {
                var citations = response.citations().stream()
                        .map(c -> new CollectionSample.Citation(c.url(), c.snippet(), c.origin())).toList();
                return new CollectionSample(response.answer(), response.model(), citations, response.failure(), null, attempts);
            }
            // 较长的 Retry-After 留到下一批处理，避免提前发送或长时间占用请求线程。
            long delay = response.retryAfterSeconds() == null ? 250L * (1 << retry) : response.retryAfterSeconds() * 1000;
            try {
                Thread.sleep(delay);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return new CollectionSample(null, null, List.of(), "API_INTERRUPTED", null, attempts);
            }
        }
    }

    @Override
    /** 失败样本计入本批题量。事实准确性和引用有效性留待正式核验。 */
    public ChannelSummary summarize(MonitoringChannelRow channel, List<Observation> observations) {
        int succeeded = (int) observations.stream().filter(item -> item.sample().failure() == null).count();
        int failed = observations.size() - succeeded;
        return new ApiSummary(channel.name(), channel.layer(), observations.size(), succeeded, failed,
                failed == 0 ? "SUCCEEDED" : succeeded == 0 ? "FAILED" : "PARTIAL");
    }

    private record ApiSummary(String platform, String layer, int samples, int succeeded, int failed, String status)
            implements ChannelSummary {}
}
