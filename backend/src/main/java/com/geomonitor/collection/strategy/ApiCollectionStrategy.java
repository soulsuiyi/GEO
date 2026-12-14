package com.geomonitor.collection.strategy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.geomonitor.collection.api.PlatformClient;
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
public final class ApiCollectionStrategy implements CollectionStrategy {
    /** 单次用户提交上限，后台按平台和题目拆分。 */
    private static final int MAX_QUESTIONS = 100;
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

    /** 一次租约只发送一次请求，重试时间落库后释放工作线程。 */
    public PlatformClient.Response request(MonitoringChannelRow channel, String question, Integer timeoutMs) {
        if (!enabled || !supports(channel)) return PlatformClient.Response.failed("API_CHANNEL_DISABLED");
        try {
            String key = keys.resolve(channel.id(), channel.adapterCode());
            return "".equals(key) ? PlatformClient.Response.failed("API_KEY_MISSING")
                    : clients.get(channel.adapterCode()).collect(question, key, timeoutMs);
        } catch (IllegalStateException invalid) {
            return PlatformClient.Response.failed("API_CONFIGURATION_INVALID");
        }
    }

    public boolean retryable(String failure, int attempt, Integer channelRetries) {
        return failure != null && attempt <= (channelRetries == null ? retries : channelRetries) && (RETRYABLE.contains(failure) || "LEASE_EXPIRED".equals(failure));
    }

    @Override
    public CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts) {
        var response = request(channel, question.questionText(), null);
        return new CollectionSample(response.answer(), response.model(), response.citations().stream()
                .map(c -> new CollectionSample.Citation(c.url(), c.snippet(), c.origin())).toList(), response.failure(), null);
    }

    @Override
    /** 失败样本计入本批题量。事实准确性和引用有效性留待正式核验。 */
    public ChannelSummary summarize(MonitoringChannelRow channel, List<Observation> observations) {
        int succeeded = (int) observations.stream().filter(item -> item.sample().failure() == null).count();
        return summary(channel, observations.size(), succeeded);
    }

    public ChannelSummary summary(MonitoringChannelRow channel, int samples, int succeeded) {
        int failed = samples - succeeded;
        return new ApiSummary(channel.name(), channel.layer(), samples, succeeded, failed,
                failed == 0 ? "SUCCEEDED" : succeeded == 0 ? "FAILED" : "PARTIAL");
    }

    private record ApiSummary(String platform, String layer, int samples, int succeeded, int failed, String status)
            implements ChannelSummary {}
}
