/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.databind.JsonNode
 *  com.fasterxml.jackson.databind.ObjectMapper
 */
package com.chua.starter.docker.support;

import com.chua.starter.docker.support.DockerHostContext;
import com.chua.starter.docker.support.DockerHostContextException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class DockerHostContextCodec {
    public static final String HEADER = "X-Docker-Host-Token";
    private static final String AAD = "chua-docker-host-context-v1";
    private static final int TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final int FORMAT_VERSION = 1;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;
    private final long ttlSeconds;
    private final ObjectMapper mapper;

    public DockerHostContextCodec(byte[] keyBytes, long ttlSeconds) {
        if (keyBytes == null || keyBytes.length != 32) {
            throw new IllegalArgumentException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u5bc6\u94a5\u5fc5\u987b\u4e3a 32 \u5b57\u8282\uff08AES-256\uff09");
        }
        this.key = new SecretKeySpec(keyBytes, "AES");
        this.ttlSeconds = ttlSeconds <= 0L ? 300L : ttlSeconds;
        this.mapper = new ObjectMapper();
    }

    public static DockerHostContextCodec fromBase64Key(String base64Key, long ttlSeconds) {
        byte[] bytes;
        if (base64Key == null || base64Key.isBlank()) {
            bytes = new byte[32];
            RANDOM.nextBytes(bytes);
        } else {
            bytes = Base64.getDecoder().decode(base64Key.trim());
        }
        return new DockerHostContextCodec(bytes, ttlSeconds);
    }

    public Issued issue(DockerHostContext draft) {
        long expiresAt = System.currentTimeMillis() + this.ttlSeconds * 1000L;
        String nonce = DockerHostContextCodec.randomNonce();
        DockerHostContext payload = new DockerHostContext(draft.hostId(), draft.name(), draft.address(), draft.port(), draft.osType(), draft.dockerMode(), draft.dockerApiUrl(), draft.username(), draft.password(), draft.privateKey(), draft.userId(), expiresAt, nonce);
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            byte[] plain = this.mapper.writeValueAsBytes(this.toPayload(payload));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(1, (Key)this.key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(AAD.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plain);
            Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
            String token = encoder.encodeToString(iv) + "." + encoder.encodeToString(encrypted);
            return new Issued(token, expiresAt);
        }
        catch (Exception e) {
            throw new IllegalStateException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u7b7e\u53d1\u5931\u8d25: " + e.getMessage(), e);
        }
    }

    public DockerHostContext verify(String token) {
        if (token == null || token.isBlank()) {
            throw new DockerHostContextException("\u7f3a\u5c11 Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c");
        }
        try {
            int dot = token.indexOf(46);
            if (dot <= 0 || dot == token.length() - 1) {
                throw new DockerHostContextException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u683c\u5f0f\u4e0d\u6b63\u786e");
            }
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] iv = decoder.decode(token.substring(0, dot));
            byte[] encrypted = decoder.decode(token.substring(dot + 1));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(2, (Key)this.key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(AAD.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(encrypted);
            JsonNode root = this.mapper.readTree(plain);
            if (root == null || !root.isObject()) {
                throw new DockerHostContextException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u5185\u5bb9\u4e3a\u7a7a");
            }
            if (root.path("v").asInt() != 1) {
                throw new DockerHostContextException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u7248\u672c\u4e0d\u53d7\u652f\u6301");
            }
            DockerHostContext context = this.fromPayload(root);
            if (context.expiresAt() <= System.currentTimeMillis()) {
                throw new DockerHostContextException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u5df2\u8fc7\u671f\uff0c\u8bf7\u5237\u65b0\u4e3b\u673a\u540e\u91cd\u8bd5");
            }
            return context;
        }
        catch (DockerHostContextException e) {
            throw e;
        }
        catch (Exception e) {
            throw new DockerHostContextException("Docker \u4e3b\u673a\u4e0a\u4e0b\u6587\u4ee4\u724c\u65e0\u6548\u6216\u5df2\u88ab\u7be1\u6539");
        }
    }

    private Map<String, Object> toPayload(DockerHostContext context) {
        LinkedHashMap<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("v", 1);
        payload.put("hostId", context.hostId());
        payload.put("name", context.name());
        payload.put("address", context.address());
        payload.put("port", context.port());
        payload.put("osType", context.osType());
        payload.put("dockerMode", context.dockerMode());
        payload.put("dockerApiUrl", context.dockerApiUrl());
        payload.put("username", context.username());
        payload.put("password", context.password());
        payload.put("privateKey", context.privateKey());
        payload.put("userId", context.userId());
        payload.put("expiresAt", context.expiresAt());
        payload.put("nonce", context.nonce());
        return payload;
    }

    private DockerHostContext fromPayload(JsonNode root) {
        return new DockerHostContext(root.path("hostId").isNumber() ? Long.valueOf(root.path("hostId").asLong()) : null, this.text(root, "name"), this.text(root, "address"), root.path("port").isNumber() ? Integer.valueOf(root.path("port").asInt()) : null, this.text(root, "osType"), this.text(root, "dockerMode"), this.text(root, "dockerApiUrl"), this.text(root, "username"), this.text(root, "password"), this.text(root, "privateKey"), this.text(root, "userId"), root.path("expiresAt").asLong(0L), this.text(root, "nonce"));
    }

    private String text(JsonNode root, String name) {
        JsonNode node = root.path(name);
        return node.isMissingNode() || node.isNull() ? null : node.asText();
    }

    private static String randomNonce() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String keyFingerprint(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            return "";
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(base64Key.trim()));
            return HexFormat.of().formatHex(digest).substring(0, 12);
        }
        catch (Exception e) {
            return "";
        }
    }

    public record Issued(String token, long expiresAt) {
    }
}

