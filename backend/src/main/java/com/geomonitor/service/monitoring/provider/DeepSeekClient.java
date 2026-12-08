package com.geomonitor.service.monitoring.provider;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** DeepSeek 官方接口适配器。 */
@Component
@Profile("mysql")
final class DeepSeekClient implements PlatformClient {
    private final ChatCompletionsTransport transport;

    DeepSeekClient(ChatCompletionsTransport transport) {
        this.transport = transport;
    }

    @Override
    public String platformCode() {
        return "DEEPSEEK";
    }

    @Override
    public Response collect(String question) {
        return transport.collect("DEEPSEEK", "https://api.deepseek.com/chat/completions",
                "deepseek-flash", question);
    }
}
