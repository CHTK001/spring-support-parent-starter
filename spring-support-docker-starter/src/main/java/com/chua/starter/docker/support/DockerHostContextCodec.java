package com.chua.starter.docker.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Base64.Decoder;
import java.util.Base64.Encoder;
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
      if (keyBytes != null && keyBytes.length == 32) {
         this.key = new SecretKeySpec(keyBytes, "AES");
         this.ttlSeconds = ttlSeconds <= 0L ? 300L : ttlSeconds;
         this.mapper = new ObjectMapper();
      } else {
         throw new IllegalArgumentException("Docker 主机上下文密钥必须为 32 字节（AES-256）");
      }
   }

   public static DockerHostContextCodec fromBase64Key(String base64Key, long ttlSeconds) {
      byte[] bytes;
      if (base64Key != null && !base64Key.isBlank()) {
         bytes = Base64.getDecoder().decode(base64Key.trim());
      } else {
         bytes = new byte[32];
         RANDOM.nextBytes(bytes);
      }

      return new DockerHostContextCodec(bytes, ttlSeconds);
   }

   public DockerHostContextCodec.Issued issue(DockerHostContext draft) {
      long expiresAt = System.currentTimeMillis() + this.ttlSeconds * 1000L;
      String nonce = randomNonce();
      DockerHostContext payload = new DockerHostContext(
         draft.hostId(),
         draft.name(),
         draft.address(),
         draft.port(),
         draft.osType(),
         draft.dockerMode(),
         draft.dockerApiUrl(),
         draft.username(),
         draft.password(),
         draft.privateKey(),
         draft.userId(),
         expiresAt,
         nonce
      );

      try {
         byte[] iv = new byte[12];
         RANDOM.nextBytes(iv);
         byte[] plain = this.mapper.writeValueAsBytes(this.toPayload(payload));
         Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
         cipher.init(1, this.key, new GCMParameterSpec(128, iv));
         cipher.updateAAD("chua-docker-host-context-v1".getBytes(StandardCharsets.UTF_8));
         byte[] encrypted = cipher.doFinal(plain);
         Encoder encoder = Base64.getUrlEncoder().withoutPadding();
         String token = encoder.encodeToString(iv) + "." + encoder.encodeToString(encrypted);
         return new DockerHostContextCodec.Issued(token, expiresAt);
      } catch (Exception var12) {
         throw new IllegalStateException("Docker 主机上下文令牌签发失败: " + var12.getMessage(), var12);
      }
   }

   public DockerHostContext verify(String token) {
      if (token != null && !token.isBlank()) {
         try {
            int dot = token.indexOf(46);
            if (dot > 0 && dot != token.length() - 1) {
               Decoder decoder = Base64.getUrlDecoder();
               byte[] iv = decoder.decode(token.substring(0, dot));
               byte[] encrypted = decoder.decode(token.substring(dot + 1));
               Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
               cipher.init(2, this.key, new GCMParameterSpec(128, iv));
               cipher.updateAAD("chua-docker-host-context-v1".getBytes(StandardCharsets.UTF_8));
               byte[] plain = cipher.doFinal(encrypted);
               JsonNode root = this.mapper.readTree(plain);
               if (root == null || !root.isObject()) {
                  throw new DockerHostContextException("Docker 主机上下文令牌内容为空");
               } else if (root.path("v").asInt() != 1) {
                  throw new DockerHostContextException("Docker 主机上下文令牌版本不受支持");
               } else {
                  DockerHostContext context = this.fromPayload(root);
                  if (context.expiresAt() <= System.currentTimeMillis()) {
                     throw new DockerHostContextException("Docker 主机上下文令牌已过期，请刷新主机后重试");
                  } else {
                     return context;
                  }
               }
            } else {
               throw new DockerHostContextException("Docker 主机上下文令牌格式不正确");
            }
         } catch (DockerHostContextException var10) {
            throw var10;
         } catch (Exception var11) {
            throw new DockerHostContextException("Docker 主机上下文令牌无效或已被篡改");
         }
      } else {
         throw new DockerHostContextException("缺少 Docker 主机上下文令牌");
      }
   }

   private Map<String, Object> toPayload(DockerHostContext context) {
      Map<String, Object> payload = new LinkedHashMap<>();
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
      return new DockerHostContext(
         root.path("hostId").isNumber() ? root.path("hostId").asLong() : null,
         this.text(root, "name"),
         this.text(root, "address"),
         root.path("port").isNumber() ? root.path("port").asInt() : null,
         this.text(root, "osType"),
         this.text(root, "dockerMode"),
         this.text(root, "dockerApiUrl"),
         this.text(root, "username"),
         this.text(root, "password"),
         this.text(root, "privateKey"),
         this.text(root, "userId"),
         root.path("expiresAt").asLong(0L),
         this.text(root, "nonce")
      );
   }

   private String text(JsonNode root, String name) {
      JsonNode node = root.path(name);
      return !node.isMissingNode() && !node.isNull() ? node.asText() : null;
   }

   private static String randomNonce() {
      byte[] bytes = new byte[16];
      RANDOM.nextBytes(bytes);
      return HexFormat.of().formatHex(bytes);
   }

   public static String keyFingerprint(String base64Key) {
      if (base64Key != null && !base64Key.isBlank()) {
         try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(base64Key.trim()));
            return HexFormat.of().formatHex(digest).substring(0, 12);
         } catch (Exception var2) {
            return "";
         }
      } else {
         return "";
      }
   }

   public static record Issued(String token, long expiresAt) {
   }
}
