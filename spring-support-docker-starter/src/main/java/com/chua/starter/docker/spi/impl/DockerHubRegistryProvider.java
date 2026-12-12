package com.chua.starter.docker.spi.impl;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DockerHubRegistryProvider implements DockerRegistryProvider {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(DockerHubRegistryProvider.class);
   private static final String HUB_API = "https://hub.docker.com";
   private static final String LIBRARY = "library";
   private static final int TAG_LIMIT = 100;
   private final ObjectMapper objectMapper = new ObjectMapper();

   @Override
   public String type() {
      return "dockerhub";
   }

   @Override
   public String displayName() {
      return "Docker Hub";
   }

   @Override
   public List<Map<String, Object>> search(RegistryConfig cfg, String keyword, int limit) {
      String word = keyword == null ? "" : keyword.trim();
      if (word.length() < 2) {
         return new ArrayList<>();
      } else {
         String url = "https://hub.docker.com/v2/search/repositories/?query=" + RegistryHttp.encode(word) + "&page_size=" + Math.max(1, limit);

         try {
            RegistryHttp.Result result = RegistryHttp.get(url, cfg, "application/json");
            if (!result.ok()) {
               log.warn("[docker] Docker Hub 检索失败 status={}", result.status());
               return new ArrayList<>();
            } else {
               JsonNode root = this.objectMapper.readTree(result.body());
               List<Map<String, Object>> list = new ArrayList<>();

               for (JsonNode item : root.path("results")) {
                  String repo = item.path("repo_name").asText("");
                  if (!repo.isEmpty()) {
                     Map<String, Object> row = new LinkedHashMap<>();
                     row.put("name", repo);
                     row.put("description", item.path("short_description").asText(""));
                     row.put("stars", item.path("star_count").asInt(0));
                     row.put("official", item.path("is_official").asBoolean(false));
                     row.put("pullRef", this.pullRef(cfg, repo));
                     list.add(row);
                     if (list.size() >= limit) {
                        break;
                     }
                  }
               }

               return list;
            }
         } catch (InterruptedException var13) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
         } catch (Exception var14) {
            log.warn("[docker] Docker Hub 检索异常: {}", var14.getMessage());
            return new ArrayList<>();
         }
      }
   }

   @Override
   public List<String> tags(RegistryConfig cfg, String image) {
      String name = this.normalize(image);
      if (name.isEmpty()) {
         return new ArrayList<>();
      } else {
         String namespace = cfg != null && RegistryHttp.hasText(cfg.getNamespace()) ? cfg.getNamespace().trim() : null;
         int slash = name.indexOf(47);
         if (slash > 0) {
            namespace = name.substring(0, slash);
            name = name.substring(slash + 1);
         }

         String repo = (StringUtils.isEmpty(namespace) ? "library" : namespace) + "/" + name;
         String url = "https://hub.docker.com/v2/repositories/" + repo + "/tags?page_size=100";

         try {
            RegistryHttp.Result result = RegistryHttp.get(url, cfg, "application/json");
            if (!result.ok()) {
               log.warn("[docker] Docker Hub 标签查询失败 status={} image={}", result.status(), image);
               return new ArrayList<>();
            } else {
               JsonNode root = this.objectMapper.readTree(result.body());
               List<String> tags = new ArrayList<>();

               for (JsonNode item : root.path("results")) {
                  String tag = item.path("name").asText("");
                  if (!tag.isEmpty()) {
                     tags.add(tag);
                  }
               }

               return tags;
            }
         } catch (InterruptedException var14) {
            Thread.currentThread().interrupt();
            return new ArrayList<>();
         } catch (Exception var15) {
            log.warn("[docker] Docker Hub 标签查询异常 image={}: {}", image, var15.getMessage());
            return new ArrayList<>();
         }
      }
   }

   @Override
   public String pullRef(RegistryConfig cfg, String image) {
      String name = this.normalize(image);
      if (name.isEmpty()) {
         return "";
      } else {
         if (cfg != null && RegistryHttp.hasText(cfg.getNamespace()) && !name.contains("/")) {
            name = cfg.getNamespace().trim() + "/" + name;
         }

         String host = cfg == null ? "" : RegistryHttp.host(cfg.getUrl());
         return host.isEmpty() ? name : host + "/" + name;
      }
   }

   @Override
   public boolean test(RegistryConfig cfg) {
      try {
         RegistryHttp.Result result = RegistryHttp.get("https://hub.docker.com/v2/repositories/library/nginx/", cfg, "application/json");
         return result.ok();
      } catch (InterruptedException var3) {
         Thread.currentThread().interrupt();
         return false;
      } catch (Exception var4) {
         log.warn("[docker] Docker Hub 连通性测试失败: {}", var4.getMessage());
         return false;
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

         for (String prefix : List.of("docker.io/", "index.docker.io/", "registry-1.docker.io/", "hub.docker.com/")) {
            if (value.startsWith(prefix)) {
               value = value.substring(prefix.length());
            }
         }

         return value;
      }
   }
}
