package com.chua.starter.docker.spi.impl;

import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class GenericV2RegistryProvider implements DockerRegistryProvider {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(GenericV2RegistryProvider.class);
   private static final int CATALOG_FACTOR = 10;
   private static final int CATALOG_MAX = 500;
   private final ObjectMapper objectMapper = new ObjectMapper();

   @Override
   public String type() {
      return "generic-v2";
   }

   @Override
   public String displayName() {
      return "通用 Registry v2";
   }

   @Override
   public List<Map<String, Object>> search(RegistryConfig cfg, String keyword, int limit) {
      String base = this.base(cfg);
      if (base.isEmpty()) {
         return new ArrayList<>();
      } else {
         int size = Math.min(500, Math.max(1, limit) * 10);
         String word = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

         try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/_catalog?n=" + size, cfg, "application/json");
            if (!result.ok()) {
               log.warn("[docker] Registry 目录查询失败 status={} url={}", result.status(), base);
               return new ArrayList<>();
            } else {
               JsonNode root = this.objectMapper.readTree(result.body());
               List<Map<String, Object>> list = new ArrayList<>();

               for (JsonNode item : root.path("repositories")) {
                  String name = item.asText("");
                  if (!name.isEmpty() && (word.isEmpty() || name.toLowerCase(Locale.ROOT).contains(word))) {
                     Map<String, Object> row = new LinkedHashMap<>();
                     row.put("name", name);
                     row.put("description", "");
                     row.put("stars", 0);
                     row.put("official", false);
                     row.put("pullRef", this.pullRef(cfg, name));
                     list.add(row);
                     if (list.size() >= limit) {
                        break;
                     }
                  }
               }

               return list;
            }
         } catch (InterruptedException var14) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
         } catch (Exception var15) {
            log.warn("[docker] Registry 目录查询异常 url={}: {}", base, var15.getMessage());
            return new ArrayList<>();
         }
      }
   }

   @Override
   public List<String> tags(RegistryConfig cfg, String image) {
      String base = this.base(cfg);
      String name = this.normalize(image);
      if (!base.isEmpty() && !name.isEmpty()) {
         try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/" + name + "/tags/list", cfg, "application/json");
            if (!result.ok()) {
               log.warn("[docker] Registry 标签查询失败 status={} image={}", result.status(), image);
               return new ArrayList<>();
            } else {
               JsonNode root = this.objectMapper.readTree(result.body());
               List<String> tags = new ArrayList<>();

               for (JsonNode item : root.path("tags")) {
                  String tag = item.asText("");
                  if (!tag.isEmpty()) {
                     tags.add(tag);
                  }
               }

               return tags;
            }
         } catch (InterruptedException var11) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
         } catch (Exception var12) {
            log.warn("[docker] Registry 标签查询异常 image={}: {}", image, var12.getMessage());
            return new ArrayList<>();
         }
      } else {
         return new ArrayList<>();
      }
   }

   @Override
   public String pullRef(RegistryConfig cfg, String image) {
      String name = this.normalize(image);
      if (!name.isEmpty() && cfg != null) {
         String host = RegistryHttp.host(cfg.getUrl());
         return host.isEmpty() ? name : host + "/" + name;
      } else {
         return name;
      }
   }

   @Override
   public boolean test(RegistryConfig cfg) {
      String base = this.base(cfg);
      if (base.isEmpty()) {
         return false;
      } else {
         try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/", cfg, "application/json");
            return result.ok() || result.status() == 401 || result.status() == 403;
         } catch (InterruptedException var4) {
            Thread.currentThread().interrupt();
            return false;
         } catch (Exception var5) {
            log.warn("[docker] Registry 连通性测试失败: {}", var5.getMessage());
            return false;
         }
      }
   }

   private String base(RegistryConfig cfg) {
      if (cfg != null && RegistryHttp.hasText(cfg.getUrl())) {
         String url = cfg.getUrl().trim();
         if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
         }

         while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
         }

         if (!url.endsWith("/v2")) {
            url = url + "/v2";
         }

         return url;
      } else {
         return "";
      }
   }

   private String normalize(String image) {
      if (image == null) {
         return "";
      } else {
         String value = image.trim();

         while (value.startsWith("/")) {
            value = value.substring(1);
         }

         while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
         }

         return value;
      }
   }
}
