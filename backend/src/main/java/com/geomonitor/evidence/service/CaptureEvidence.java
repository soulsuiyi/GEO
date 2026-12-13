package com.geomonitor.evidence.service;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.collection.device.dto.DeviceCaptureCitation;

/** 真实端自动采集和人工采样共用的证据格式与大小校验。 */
public final class CaptureEvidence {
    private static final int MAX_SCREENSHOT_BYTES = 1_048_576;
    private static final int MAX_CITATIONS = 30;

    private CaptureEvidence() {}

    public static List<DeviceCaptureCitation> validatedCitations(List<DeviceCaptureCitation> citations) {
        if (citations == null) {
            return List.of();
        }
        if (citations.size() > MAX_CITATIONS) {
            throw invalid("引用数量超过上限");
        }
        for (var citation : citations) {
            if (citation == null || citation.url() == null || citation.url().length() > 2048
                    || (citation.snippet() != null && citation.snippet().length() > 2000)) {
                throw invalid("引用地址或标题无效");
            }
            try {
                URI url = URI.create(citation.url());
                if (url.getHost() == null || url.getUserInfo() != null
                        || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))) {
                    throw invalid("引用地址必须为 HTTP 或 HTTPS 链接");
                }
            } catch (IllegalArgumentException ex) {
                throw invalid("引用地址格式无效");
            }
        }
        return citations;
    }

    /** 仅接收体积和画布尺寸受限的 PNG，避免把任意内容作为图片附加。 */
    public static byte[] decodeScreenshot(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() > 4 * ((MAX_SCREENSHOT_BYTES + 2) / 3)) {
            throw invalid("截图超过 1 MiB");
        }
        byte[] png;
        try {
            png = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException ex) {
            throw invalid("截图编码无效");
        }
        if (png.length < 33 || png.length > MAX_SCREENSHOT_BYTES) {
            throw invalid("截图大小无效");
        }
        var header = ByteBuffer.wrap(png);
        if (header.getLong() != 0x89504e470d0a1a0aL || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw invalid("截图必须为 PNG");
        }
        int width = header.getInt();
        int height = header.getInt();
        if (width < 1 || width > 4096 || height < 1 || height > 4096) {
            throw invalid("截图尺寸无效");
        }
        return png;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
