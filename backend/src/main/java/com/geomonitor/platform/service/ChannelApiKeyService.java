package com.geomonitor.platform.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.platform.repository.ChannelApiKeyRepository;
import com.geomonitor.platform.repository.PlatformConfigRepository;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

/** API 密钥只在执行前解密，管理接口只返回配置状态。 */
@Service
@Profile("mysql")
public class ChannelApiKeyService {
    private static final int NONCE_BYTES = 12;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ChannelApiKeyRepository keys;
    private final PlatformConfigRepository configs;
    private final TenantRepository tenants;
    private final SecretKeySpec master;

    public ChannelApiKeyService(ChannelApiKeyRepository keys, PlatformConfigRepository configs,
                                TenantRepository tenants, @Value("${GEO_CHANNEL_KEY_MASTER:}") String configuredMaster) {
        this.keys = keys;
        this.configs = configs;
        this.tenants = tenants;
        this.master = configuredMaster.isBlank() ? null : decodeMaster(configuredMaster);
    }

    public String status(Viewer actor, long platform, long channel) {
        PlatformConfigService.requirePlatformAdmin(actor);
        var current = configs.channel(platform, channel).orElseThrow(BusinessErrors::notFound);
        requireApi(current.sourceLayer());
        return keys.find(channel).map(key -> key.encryptedKey() != null && key.adapterCode().equals(current.adapterCode())
                ? "CONFIGURED" : "CLEARED").orElse("ENVIRONMENT_FALLBACK");
    }

    @Transactional
    public void change(Viewer actor, long platform, long channel, String value) {
        PlatformConfigService.requirePlatformAdmin(actor);
        configs.lockPlatform(platform).orElseThrow(BusinessErrors::notFound);
        var current = configs.lockChannel(platform, channel).orElseThrow(BusinessErrors::notFound);
        requireApi(current.sourceLayer());
        if (current.adapterCode() == null) throw BusinessErrors.conflict("请先选择 API 采集实现");
        byte[] encrypted = null;
        if (value != null) {
            String key = value.strip();
            if (!key.matches("[!-~]{1,1024}")) throw BusinessErrors.badRequest("请输入有效的 API Key");
            if (master == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "请先配置渠道密钥加密主密钥");
            }
            encrypted = encrypt(channel,current.adapterCode(),key);
        }
        keys.save(channel,current.adapterCode(),encrypted);
        tenants.audit(null,null,actor.userId(), encrypted == null ? "CLEAR_KEY" : "SET_KEY",
                "CHANNEL_CONFIG",channel,UUID.randomUUID().toString());
    }

    /** null 表示沿用环境变量，空串表示明确停止使用密钥。 */
    public String resolve(long channel, String adapter) {
        var saved = keys.find(channel);
        if (saved.isEmpty()) return null;
        var key = saved.get();
        if (key.encryptedKey() == null || !key.adapterCode().equals(adapter)) return "";
        return decrypt(channel,adapter,key.encryptedKey());
    }

    // 不同用途采用不同的 GCM 附加认证数据，避免密文跨用途或跨渠道复用。
    byte[] encryptReview(long channel, String adapter, String value) {
        if (master == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"请配置加密主密钥");
        if (!value.matches("[!-~]{1,1024}")) throw BusinessErrors.badRequest("核验密钥格式无效");
        return encrypt(channel,"REVIEW:"+adapter,value);
    }

    String decryptReview(long channel, String adapter, byte[] encrypted) {
        return decrypt(channel,"REVIEW:"+adapter,encrypted);
    }

    private String decrypt(long channel, String adapter, byte[] encrypted) {
        if (master == null) throw unavailable();
        try {
            var data = ByteBuffer.wrap(encrypted);
            var nonce = new byte[NONCE_BYTES];
            data.get(nonce);
            return new String(cipher(Cipher.DECRYPT_MODE,nonce,channel,adapter)
                    .doFinal(encrypted,NONCE_BYTES,data.remaining()),StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException failure) {
            throw unavailable();
        }
    }

    private byte[] encrypt(long channel, String adapter, String key) {
        var nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        try {
            var encrypted = cipher(Cipher.ENCRYPT_MODE,nonce,channel,adapter).doFinal(key.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
        } catch (GeneralSecurityException failure) {
            throw unavailable();
        }
    }

    private Cipher cipher(int mode, byte[] nonce, long channel, String adapter) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,master,new GCMParameterSpec(128,nonce));
        cipher.updateAAD((channel + ":" + adapter).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static SecretKeySpec decodeMaster(String value) {
        try {
            byte[] decoded = Base64.getDecoder().decode(value.strip());
            if (decoded.length == 32) return new SecretKeySpec(decoded,"AES");
        } catch (IllegalArgumentException ignored) {
            // 配置错误不回显主密钥。
        }
        throw new IllegalArgumentException("GEO_CHANNEL_KEY_MASTER 须为 32 字节的 Base64 编码");
    }

    private static void requireApi(String layer) {
        if (!"API".equals(layer)) throw BusinessErrors.badRequest("仅 API 渠道可配置密钥");
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("渠道 API 密钥无法解密或加密");
    }
}
