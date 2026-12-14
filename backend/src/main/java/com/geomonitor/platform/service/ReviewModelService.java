package com.geomonitor.platform.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.collection.api.PlatformClient;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.platform.dto.ReviewModelRequest;
import com.geomonitor.platform.dto.ReviewModelResponse;
import com.geomonitor.platform.entity.ReviewModelConfig;
import com.geomonitor.platform.repository.PlatformConfigRepository;
import com.geomonitor.platform.repository.ReviewModelRepository;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

/** 管理端配置优先。仅复用现有适配器的服务端地址，禁止表单指定请求地址。 */
@Service
@Profile("mysql")
public class ReviewModelService {
    private final ReviewModelRepository models;
    private final PlatformConfigRepository platforms;
    private final ChannelApiKeyService keys;
    private final TenantRepository tenants;
    private final Map<String,PlatformClient> clients;

    public ReviewModelService(ReviewModelRepository models, PlatformConfigRepository platforms,
                              ChannelApiKeyService keys, TenantRepository tenants, List<PlatformClient> clients) {
        this.models = models;
        this.platforms = platforms;
        this.keys = keys;
        this.tenants = tenants;
        this.clients = clients.stream().collect(Collectors.toUnmodifiableMap(PlatformClient::adapterCode,Function.identity()));
    }

    public ReviewModelResponse status(Viewer actor, boolean environmentEnabled) {
        PlatformConfigService.requirePlatformAdmin(actor);
        var config = models.current().orElse(null);
        if (config == null) return new ReviewModelResponse(false,environmentEnabled,environmentEnabled,null,"",15000,true,false);
        return new ReviewModelResponse(true,config.enabled(),ready(config),config.channelId(),config.modelName(),
                config.timeoutMs(),config.useChannelKey(),config.encryptedKey()!=null);
    }

    public java.util.Optional<ReviewModelConfig> current() {
        return models.current();
    }

    public boolean ready(ReviewModelConfig config) {
        return config.enabled() && clients.containsKey(config.adapterCode())
                && models.available(config.channelId(),config.adapterCode()) && key(config)!=null;
    }

    private String key(ReviewModelConfig config) {
        try {
            String value = config.useChannelKey() ? keys.resolve(config.channelId(),config.adapterCode())
                    : keys.decryptReview(config.channelId(),config.adapterCode(),config.encryptedKey());
            return value == null || value.isBlank() ? null : value;
        } catch (IllegalStateException missing) {
            return null;
        }
    }

    public PlatformClient.Response analyze(ReviewModelConfig config, String prompt) {
        var client = clients.get(config.adapterCode());
        if (!config.enabled() || client==null || !models.available(config.channelId(),config.adapterCode())) {
            return PlatformClient.Response.failed("REVIEW_DISABLED");
        }
        String key = key(config);
        if (key==null) return PlatformClient.Response.failed("API_KEY_MISSING");
        return client.collect(prompt,key,config.timeoutMs(),config.modelName());
    }

    @Transactional
    public void save(Viewer actor, ReviewModelRequest input) {
        PlatformConfigService.requirePlatformAdmin(actor);
        var platform = platforms.lockPlatform(input.platformId()).orElseThrow(BusinessErrors::notFound);
        var channel = platforms.lockChannel(platform.id(),input.channelId()).orElseThrow(BusinessErrors::notFound);
        String adapter = channel.adapterCode();
        if (!platform.enabled() || !channel.enabled() || !"API".equals(channel.code()) || adapter==null
                || !clients.containsKey(adapter) || !clients.get(adapter).platformCode().equals(platform.code())) {
            throw BusinessErrors.badRequest("请选择启用且已绑定实现的 API 渠道");
        }
        if (input.modelName()==null || !input.modelName().matches("[a-zA-Z0-9][a-zA-Z0-9._:/-]{0,127}")
                || input.timeoutMs()<100 || input.timeoutMs()>15000) {
            throw BusinessErrors.badRequest("请检查模型名称和超时范围");
        }
        byte[] encrypted = null;
        if (input.useChannelKey()) {
            if (input.key()!=null && !input.key().isBlank()) throw BusinessErrors.badRequest("复用渠道密钥时无需传入密钥");
            String key;
            try {
                key = keys.resolve(channel.id(),adapter);
            } catch (IllegalStateException unavailable) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法解密所选渠道密钥");
            }
            if (key==null || key.isBlank()) throw BusinessErrors.conflict("请先在渠道保存 API Key");
        } else if (input.key()!=null && !input.key().isBlank()) {
            encrypted = keys.encryptReview(channel.id(),adapter,input.key().strip());
        } else {
            encrypted = models.current().filter(c -> c.channelId()==channel.id() && c.adapterCode().equals(adapter))
                    .map(ReviewModelConfig::encryptedKey).orElseThrow(() -> BusinessErrors.conflict("请输入独立核验密钥"));
        }
        models.save(channel.id(),adapter,input.modelName(),input.timeoutMs(),input.useChannelKey(),
                encrypted,input.enabled(),actor.userId());
        audit(actor,"SAVE");
    }

    @Transactional
    public void disable(Viewer actor) {
        PlatformConfigService.requirePlatformAdmin(actor);
        if (models.current().isEmpty()) throw BusinessErrors.conflict("尚未保存后台配置");
        models.disable(actor.userId());
        audit(actor,"DISABLE");
    }

    @Transactional
    public void reset(Viewer actor) {
        PlatformConfigService.requirePlatformAdmin(actor);
        models.reset();
        audit(actor,"RESET");
    }

    private void audit(Viewer actor, String action) {
        tenants.audit(null,null,actor.userId(),action,"REVIEW_MODEL",1L,UUID.randomUUID().toString());
    }
}
