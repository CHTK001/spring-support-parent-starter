package com.chua.starter.docker.service;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.common.support.log.MdcWrap;
import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class RegistryService {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(RegistryService.class);
   public static final String BUILTIN_ID = "dockerhub";
   private static final String TYPE_DOCKERHUB = "dockerhub";
   private static final int DEFAULT_LIMIT = 25;
   private static final int MAX_LIMIT = 100;
   private static final String PASSWORD_MASK = "******";
   private final ObjectMapper objectMapper = new ObjectMapper();
   private final JsonFileStore store;
   private final Map<String, DockerRegistryProvider> providerIndex = new LinkedHashMap<>();
   private final ExecutorService searchPool = MdcWrap.decorate(Executors.newVirtualThreadPerTaskExecutor());

   public RegistryService(List<DockerRegistryProvider> providers) {
      if (providers != null) {
         for (DockerRegistryProvider provider : providers) {
            this.providerIndex.put(provider.type(), provider);
         }
      }

      this.store = new JsonFileStore(Paths.get(System.getProperty("user.home"), ".monitor", "docker", "registries.json"), this.objectMapper);
      this.ensureBuiltin();
   }

   public List<Map<String, Object>> list() {
      List<RegistryConfig> configs = this.loadAll();
      configs.sort(
         Comparator.<RegistryConfig, Boolean>comparing(c -> !Boolean.TRUE.equals(c.getBuiltin())).thenComparing(c -> c.getName() == null ? "" : c.getName())
      );
      List<Map<String, Object>> out = new ArrayList<>();

      for (RegistryConfig config : configs) {
         out.add(this.view(config));
      }

      return out;
   }

   public Map<String, Object> save(Map<String, Object> body) {
      if (body == null) {
         throw new IllegalArgumentException("镜像库配置不能为空");
      } else {
         String id = this.text(body.get("id"));
         String type = this.text(body.get("type"));
         String name = this.text(body.get("name"));
         String url = this.text(body.get("url"));
         String username = this.text(body.get("username"));
         String password = this.text(body.get("password"));
         String namespace = this.text(body.get("namespace"));
         Object enabledRaw = body.get("enabled");
         boolean enabled = enabledRaw == null || Boolean.parseBoolean(String.valueOf(enabledRaw));
         if (type.isEmpty()) {
            type = "dockerhub";
         }

         if (!this.providerIndex.containsKey(type)) {
            throw new IllegalArgumentException("不支持的镜像库类型: " + type + "，可用类型: " + this.providerIndex.keySet());
         } else {
            if (name.isEmpty()) {
               name = this.providerIndex.get(type).displayName();
            }

            this.store.lock.lock();

            Map var15;
            try {
               List<RegistryConfig> configs = this.loadAll();
               RegistryConfig target = null;

               for (RegistryConfig config : configs) {
                  if (id.equals(config.getId())) {
                     target = config;
                     break;
                  }
               }

               boolean created = target == null;
               if (created) {
                  target = new RegistryConfig();
                  target.setId(id.isEmpty() ? UUID.randomUUID().toString() : id);
                  target.setBuiltin(false);
                  target.setCreatedAt(now());
                  configs.add(target);
               }

               boolean builtin = Boolean.TRUE.equals(target.getBuiltin());
               target.setName(name);
               if (!builtin) {
                  target.setType(type);
               }

               target.setUrl(url);
               target.setUsername(username);
               target.setNamespace(namespace);
               target.setEnabled(enabled);
               target.setUpdatedAt(now());
               if (!password.isEmpty() && !"******".equals(password)) {
                  target.setPassword(password);
               }

               this.store.write(configs);
               log.info("[docker] {} 镜像库 {} ({})", new Object[]{created ? "新增" : "更新", target.getId(), target.getName()});
               var15 = this.view(target);
            } finally {
               this.store.lock.unlock();
            }

            return var15;
         }
      }
   }

   public boolean delete(String id) {
      if (id != null && !id.isBlank()) {
         this.store.lock.lock();

         boolean var9;
         try {
            List<RegistryConfig> configs = this.loadAll();
            RegistryConfig target = null;

            for (RegistryConfig config : configs) {
               if (id.equals(config.getId())) {
                  target = config;
                  break;
               }
            }

            if (target != null) {
               if (Boolean.TRUE.equals(target.getBuiltin())) {
                  throw new IllegalArgumentException("内置镜像库不可删除: " + target.getName());
               }

               configs.remove(target);
               this.store.write(configs);
               return true;
            }

            var9 = false;
         } finally {
            this.store.lock.unlock();
         }

         return var9;
      } else {
         throw new IllegalArgumentException("镜像库标识不能为空");
      }
   }

   public Map<String, Object> test(String id) {
      Map<String, Object> out = new LinkedHashMap<>();

      RegistryConfig config;
      try {
         config = this.config(id);
      } catch (Exception var6) {
         out.put("ok", false);
         out.put("message", var6.getMessage());
         return out;
      }

      try {
         boolean ok = this.providerFor(config.getType()).test(config);
         out.put("ok", ok);
         out.put("message", ok ? "连接成功" : "连接失败，请检查地址、凭据与网络");
      } catch (Exception var5) {
         log.warn("[docker] 镜像库测试异常 id={}: {}", id, var5.getMessage());
         out.put("ok", false);
         out.put("message", "连接失败: " + var5.getMessage());
      }

      return out;
   }

   public List<Map<String, Object>> search(String keyword, String registryId, Integer limit) {
      String word = keyword == null ? "" : keyword.trim();
      if (word.length() < 2) {
         return new ArrayList<>();
      } else {
         int size = limit != null && limit >= 1 ? Math.min(limit, 100) : 25;
         if (registryId != null && !registryId.isBlank()) {
            RegistryConfig config = this.config(registryId);
            if (!config.enabledOrDefault()) {
               throw new IllegalArgumentException("镜像库已禁用: " + config.getName());
            } else {
               return this.decorate(config, word, size);
            }
         } else {
            List<RegistryConfig> enabled = new ArrayList<>();

            for (RegistryConfig config : this.loadAll()) {
               if (config.enabledOrDefault()) {
                  enabled.add(config);
               }
            }

            List<CompletableFuture<List<Map<String, Object>>>> tasks = new ArrayList<>();

            for (RegistryConfig configx : enabled) {
               tasks.add(CompletableFuture.supplyAsync(() -> this.decorate(configx, word, size), this.searchPool));
            }

            Map<String, Map<String, Object>> merged = new LinkedHashMap<>();

            for (CompletableFuture<List<Map<String, Object>>> task : tasks) {
               try {
                  for (Map<String, Object> row : task.join()) {
                     merged.putIfAbsent(String.valueOf(row.get("pullRef")), row);
                  }
               } catch (Exception var13) {
                  log.warn("[docker] 并发检索单库失败: {}", var13.getMessage());
               }
            }

            List<Map<String, Object>> out = new ArrayList<>(merged.values());
            out.sort(
               Comparator.<Map<String, Object>, Boolean>comparing(rowx -> !Boolean.TRUE.equals(rowx.get("official")))
                  .thenComparing(rowx -> -((Number) rowx.getOrDefault("stars", 0)).intValue())
            );
            return out;
         }
      }
   }

   public List<String> tags(String id, String image) {
      if (image != null && !image.isBlank()) {
         RegistryConfig config = this.config(id);
         return this.providerFor(config.getType()).tags(config, image.trim());
      } else {
         throw new IllegalArgumentException("镜像名不能为空");
      }
   }

   public List<Map<String, String>> types() {
      List<Map<String, String>> out = new ArrayList<>();

      for (DockerRegistryProvider provider : this.providerIndex.values()) {
         Map<String, String> item = new LinkedHashMap<>();
         item.put("type", provider.type());
         item.put("displayName", provider.displayName());
         out.add(item);
      }

      return out;
   }

   public String pullRef(String registryId, String image) {
      if (image != null && !image.isBlank()) {
         String name = image.trim();
         if (registryId != null && !registryId.isBlank()) {
            RegistryConfig config = this.config(registryId);
            if (!config.enabledOrDefault()) {
               throw new IllegalArgumentException("镜像库已禁用: " + config.getName());
            } else {
               String ref = this.providerFor(config.getType()).pullRef(config, name);
               return ref != null && !ref.isBlank() ? ref : name;
            }
         } else {
            return name;
         }
      } else {
         throw new IllegalArgumentException("镜像名不能为空");
      }
   }

   public RegistryConfig config(String id) {
      if (id != null && !id.isBlank()) {
         for (RegistryConfig config : this.loadAll()) {
            if (id.equals(config.getId())) {
               return config;
            }
         }

         throw new IllegalArgumentException("镜像库不存在: " + id);
      } else {
         throw new IllegalArgumentException("镜像库标识不能为空");
      }
   }

   public String loginHost(RegistryConfig config) {
      String host = this.hostOf(config.getUrl());
      return host.isEmpty() ? "docker.io" : host;
   }

   public String hostOf(String url) {
      if (url != null && !url.isBlank()) {
         String value = url.trim();
         int scheme = value.indexOf("://");
         if (scheme >= 0) {
            value = value.substring(scheme + 3);
         }

         int slash = value.indexOf(47);
         if (slash >= 0) {
            value = value.substring(0, slash);
         }

         value = value.trim().toLowerCase();
         return !"hub.docker.com".equals(value) && !"docker.io".equals(value) && !"index.docker.io".equals(value) && !"registry-1.docker.io".equals(value)
            ? value
            : "";
      } else {
         return "";
      }
   }

   private DockerRegistryProvider providerFor(String type) {
      DockerRegistryProvider provider = this.providerIndex.get(type);
      if (provider == null) {
         throw new IllegalStateException("没有可用的镜像库实现，type=" + type + "，已注册: " + this.providerIndex.keySet());
      } else {
         return provider;
      }
   }

   private List<Map<String, Object>> decorate(RegistryConfig config, String word, int size) {
      List<Map<String, Object>> out = new ArrayList<>();

      try {
         for (Map<String, Object> row : this.providerFor(config.getType()).search(config, word, size)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("registryId", config.getId());
            item.put("registryName", config.getName());
            item.put("name", row.getOrDefault("name", ""));
            item.put("description", row.getOrDefault("description", ""));
            item.put("stars", row.getOrDefault("stars", 0));
            item.put("official", row.getOrDefault("official", false));
            item.put("pullRef", row.getOrDefault("pullRef", ""));
            out.add(item);
         }
      } catch (Exception var8) {
         log.warn("[docker] 镜像库 {} 检索失败: {}", config.getName(), var8.getMessage());
      }

      return out;
   }

   private List<RegistryConfig> loadAll() {
      return this.store.readList(RegistryConfig.class);
   }

   private Map<String, Object> view(RegistryConfig config) {
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("id", config.getId());
      out.put("name", config.getName());
      out.put("type", config.getType());
      out.put("url", config.getUrl());
      out.put("username", config.getUsername());
      out.put("namespace", config.getNamespace());
      out.put("enabled", config.enabledOrDefault());
      out.put("builtin", Boolean.TRUE.equals(config.getBuiltin()));
      out.put("hasPassword", StringUtils.isNotEmpty(config.getPassword()));
      return out;
   }

   private void ensureBuiltin() {
      this.store.lock.lock();

      try {
         List<RegistryConfig> configs = this.loadAll();
         Iterator builtin = configs.iterator();

         RegistryConfig config;
         do {
            if (!builtin.hasNext()) {
               RegistryConfig builtinx = new RegistryConfig();
               builtinx.setId("dockerhub");
               builtinx.setName("Docker Hub");
               builtinx.setType("dockerhub");
               builtinx.setUrl("https://hub.docker.com");
               builtinx.setEnabled(true);
               builtinx.setBuiltin(true);
               builtinx.setCreatedAt(now());
               builtinx.setUpdatedAt(now());
               configs.add(0, builtinx);
               this.store.write(configs);
               log.info("[docker] 已初始化内置镜像库 Docker Hub");
               return;
            }

            config = (RegistryConfig)builtin.next();
         } while (!"dockerhub".equals(config.getId()));
      } catch (Exception var7) {
         log.warn("[docker] 初始化内置镜像库失败: {}", var7.getMessage());
         return;
      } finally {
         this.store.lock.unlock();
      }
   }

   private String text(Object value) {
      return value == null ? "" : String.valueOf(value).trim();
   }

   public static String now() {
      return Instant.now().toString();
   }
}
