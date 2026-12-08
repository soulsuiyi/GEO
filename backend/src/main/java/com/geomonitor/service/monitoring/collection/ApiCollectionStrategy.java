package com.geomonitor.service.monitoring.collection;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;
import com.geomonitor.service.monitoring.provider.PlatformClient;

import static com.geomonitor.common.constants.MonitoringConstants.API_MODE;
import static com.geomonitor.common.constants.MonitoringConstants.API_RULE_VERSION;

/** 真实 API 采集，按平台编码调用已注册的供应商适配器。 */
@Component
@Profile("mysql")
@Order(0)
final class ApiCollectionStrategy implements CollectionStrategy {
    /** 小样本 API 联调的单批题量上限。 */
    private static final int MAX_QUESTIONS = 10;
    private final Map<String, PlatformClient> clients;
    private final boolean enabled;

    ApiCollectionStrategy(List<PlatformClient> clients, @Value("${GEO_REAL_API_ENABLED:false}") boolean enabled) {
        // 平台编码是唯一的路由键，重复注册会在启动时暴露配置错误。
        this.clients = clients.stream().collect(Collectors.toUnmodifiableMap(PlatformClient::platformCode, Function.identity()));
        this.enabled = enabled;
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
        return "API".equals(channel.layer()) && clients.containsKey(channel.platformCode());
    }

    @Override
    public int maxQuestions() { return MAX_QUESTIONS; }

    @Override
    public int defaultQuestionLimit(int available) { return 1; }

    @Override
    public CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts) {
        // 知识库事实及标准答案供本地核验，外部调用只接收问题正文。
        var response = clients.get(channel.platformCode()).collect(question.questionText());
        var citations = response.citations().stream().map(c -> new CollectionSample.Citation(c.url(), c.snippet())).toList();
        return new CollectionSample(response.answer(), response.model(), citations, response.failure(), null);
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
