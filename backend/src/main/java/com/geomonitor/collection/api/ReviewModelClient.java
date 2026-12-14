package com.geomonitor.collection.api;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.geomonitor.platform.service.ReviewModelService;

/** 优先使用管理员配置。只有未设置后台配置时才使用历史环境变量。 */
@Component
@Profile("mysql")
public class ReviewModelClient {
    private final ChatCompletionsTransport transport;
    private final Environment env;

    private final ReviewModelService models;

    public ReviewModelClient(ChatCompletionsTransport transport, Environment env,
                             ReviewModelService models) {
        this.models = models;
        this.transport = transport;
        this.env = env;
    }

    public boolean enabled() {
        return models.current().map(models::ready).orElseGet(this::environmentEnabled);
    }

    public boolean environmentEnabled() {
        return env.getProperty("GEO_REVIEW_ENABLED",Boolean.class,false)
                && !env.getProperty("GEO_REVIEW_API_ENDPOINT","").isBlank()
                && !env.getProperty("GEO_REVIEW_MODEL","").isBlank()
                && !env.getProperty("GEO_REVIEW_API_KEY","").isBlank();
    }

    public PlatformClient.Response analyze(String prompt) {
        var config = models.current();
        if (config.isPresent()) return models.analyze(config.get(),prompt);
        if (!environmentEnabled()) return PlatformClient.Response.failed("REVIEW_DISABLED");
        return transport.collect("GEO_REVIEW","","",prompt,null,15000,null);
    }
}
