package com.geomonitor.service.monitoring.provider;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 阿里云百炼通义千问接口适配器。 */
@Component
@Profile("mysql")
final class QwenClient implements PlatformClient {
    private final ChatCompletionsTransport transport;

    QwenClient(ChatCompletionsTransport transport) {
        this.transport = transport;
    }

    @Override
    public String platformCode() {
        return "QWEN";
    }

    @Override
    /** 使用 DASHSCOPE 前缀的服务端配置，端点需要和百炼密钥所属地域匹配。 */
    public Response collect(String question) {
        return collect(question, null);
    }

    @Override
    public Response collect(String question, String channelKey) {
        return transport.collect("DASHSCOPE", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                "qwen-plus", question, channelKey);
    }
}
