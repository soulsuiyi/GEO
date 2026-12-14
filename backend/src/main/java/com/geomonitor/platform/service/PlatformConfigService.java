package com.geomonitor.platform.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.collection.api.PlatformClient;
import com.geomonitor.common.enums.ConfiguredChannelType;
import com.geomonitor.common.enums.PlatformRole;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.platform.dto.ChannelConfigRequest;
import com.geomonitor.platform.dto.CollectionAdapterOption;
import com.geomonitor.platform.dto.PlatformConfigRequest;
import com.geomonitor.platform.dto.PlatformConfigResponse;
import com.geomonitor.platform.repository.PlatformConfigRepository;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

@Service
@Profile("mysql")
public class PlatformConfigService {
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,48}");
    private final PlatformConfigRepository configs;
    private final TenantRepository tenants;
    private final List<CollectionAdapterOption> adapters;

    public PlatformConfigService(PlatformConfigRepository configs, TenantRepository tenants, List<PlatformClient> clients) {
        this.configs = configs;
        this.tenants = tenants;
        var options = new ArrayList<>(clients.stream().map(client -> new CollectionAdapterOption(
                client.adapterCode(), client.platformCode() + " API", client.platformCode(), "API")).toList());
        options.add(new CollectionAdapterOption("DEEPSEEK_WEB", "DeepSeek 网页采集", "DEEPSEEK", "WEB"));
        options.add(new CollectionAdapterOption("QWEN_WEB", "通义千问网页采集", "QWEN", "WEB"));
        options.add(new CollectionAdapterOption("DEEPSEEK_APP_ANDROID", "DeepSeek Android 采集", "DEEPSEEK", "APP_ANDROID"));
        options.add(new CollectionAdapterOption("DEEPSEEK_APP_IOS", "DeepSeek iOS 采集", "DEEPSEEK", "APP_IOS"));
        options.add(new CollectionAdapterOption("WINDOWS_UI_AUTOMATION", "Windows UI Automation", null, "DESKTOP_WINDOWS"));
        this.adapters = List.copyOf(options);
    }

    @Transactional(readOnly = true)
    public List<PlatformConfigResponse> list(Viewer actor) {
        requirePlatformAdmin(actor);
        var byPlatform = configs.channels().stream().collect(Collectors.groupingBy(channel -> channel.platformId()));
        return configs.platforms().stream().map(platform -> PlatformConfigResponse.from(platform,
                byPlatform.getOrDefault(platform.id(), List.of()))).toList();
    }

    public List<CollectionAdapterOption> adapters(Viewer actor) {
        requirePlatformAdmin(actor);
        return adapters;
    }

    @Transactional
    public long savePlatform(Viewer actor, Long id, PlatformConfigRequest input) {
        requirePlatformAdmin(actor);
        String name = AuthService.required(input.name(), 100, "请输入有效的平台名称");
        requireOrder(input.displayOrder());
        if (id != null) {
            var current = configs.lockPlatform(id).orElseThrow(BusinessErrors::notFound);
            if (!current.code().equals(input.code())) throw BusinessErrors.badRequest("平台编码创建后固定");
            configs.updatePlatform(id, name, input.enabled(), input.displayOrder());
        } else {
            if (input.code() == null || !CODE.matcher(input.code()).matches()) {
                throw BusinessErrors.badRequest("平台编码仅允许大写字母、数字和下划线");
            }
            try {
                id = configs.createPlatform(input.code(), name, input.enabled(), input.displayOrder());
            } catch (DuplicateKeyException duplicate) {
                throw BusinessErrors.conflict("平台编码已存在");
            }
            audit(actor, "CREATE", "PLATFORM_CONFIG", id);
            return id;
        }
        audit(actor, input.enabled() ? "UPDATE_ENABLED" : "UPDATE_DISABLED", "PLATFORM_CONFIG", id);
        return id;
    }

    @Transactional
    public long saveChannel(Viewer actor, long platformId, Long id, ChannelConfigRequest input) {
        requirePlatformAdmin(actor);
        requireOrder(input.displayOrder());
        var platform = configs.lockPlatform(platformId).orElseThrow(BusinessErrors::notFound);
        String adapter = input.adapterCode();
        if (adapter != null && adapter.isBlank()) adapter = null;
        if (adapter != null) {
            String code = adapter;
            boolean compatible = adapters.stream().anyMatch(option -> option.code().equals(code)
                    && option.channelCode().equals(input.code())
                    && (option.platformCode() == null || option.platformCode().equals(platform.code())));
            if (!compatible) throw BusinessErrors.badRequest("采集实现与平台或渠道不匹配");
        }
        if (id != null) {
            var current = configs.lockChannel(platformId, id).orElseThrow(BusinessErrors::notFound);
            if (!current.code().equals(input.code())) throw BusinessErrors.badRequest("渠道类型创建后固定");
            boolean changed = !Objects.equals(adapter, current.adapterCode());
            if (changed && (current.enabled() || input.enabled())) {
                throw BusinessErrors.conflict("请先停用渠道，在停用状态下改绑后再启用");
            }
            configs.updateChannel(id,input.enabled(),input.displayOrder(),adapter);
            saveApiSettings(id, input);
            if (changed) configs.cancelPreviousTasks(id);
            audit(actor, changed ? "REBIND" : input.enabled() ? "UPDATE_ENABLED" : "UPDATE_DISABLED", "CHANNEL_CONFIG", id);
            return id;
        }

        ConfiguredChannelType type;
        try {
            type = ConfiguredChannelType.valueOf(input.code() == null ? "" : input.code());
        } catch (IllegalArgumentException invalid) {
            throw BusinessErrors.badRequest("未知渠道类型");
        }
        try {
            id = configs.createChannel(platformId,type.name(),type.layer(),type.device(),
                    input.enabled(),input.displayOrder(),adapter);
        } catch (DuplicateKeyException duplicate) {
            throw BusinessErrors.conflict("该平台已配置此渠道");
        }
        saveApiSettings(id, input);
        audit(actor, "CREATE", "CHANNEL_CONFIG", id);
        return id;
    }

    private void saveApiSettings(long id, ChannelConfigRequest input) {
        var settings = input.apiSettings();
        if (settings == null) return;
        if (!"API".equals(input.code())) throw BusinessErrors.badRequest("仅 API 渠道可设置请求参数");
        requireRange(settings.apiTimeoutMs(), 100, 15000, "超时毫秒数");
        requireRange(settings.apiRetries(), 0, 3, "重试次数");
        requireRange(settings.apiConcurrency(), 1, 32, "并发上限");
        requireRange(settings.apiIntervalMs(), 0, 60000, "请求间隔毫秒数");
        configs.updateApiSettings(id, settings.apiTimeoutMs(), settings.apiRetries(),
                settings.apiConcurrency(), settings.apiIntervalMs());
    }

    private static void requireRange(Integer value, int min, int max, String name) {
        if (value != null && (value < min || value > max)) throw BusinessErrors.badRequest(name + "超出范围");
    }

    static void requirePlatformAdmin(Viewer actor) {
        if (actor.enterpriseId() != null || !PlatformRole.PLATFORM_ADMIN.name().equals(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private static void requireOrder(int order) {
        if (order < 0 || order > 9999) throw BusinessErrors.badRequest("显示顺序须在 0 至 9999 之间");
    }

    private void audit(Viewer actor, String action, String type, long id) {
        tenants.audit(null,null,actor.userId(),action,type,id,UUID.randomUUID().toString());
    }
}
