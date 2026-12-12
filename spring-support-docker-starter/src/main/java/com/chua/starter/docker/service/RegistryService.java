/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.utils.StringUtils
 *  com.chua.starter.common.support.log.MdcWrap
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Service
 */
package com.chua.starter.docker.service;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.common.support.log.MdcWrap;
import com.chua.starter.docker.service.JsonFileStore;
import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
    private final Map<String, DockerRegistryProvider> providerIndex = new LinkedHashMap<String, DockerRegistryProvider>();
    private final ExecutorService searchPool = MdcWrap.decorate((ExecutorService)Executors.newVirtualThreadPerTaskExecutor());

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
        configs.sort(Comparator.comparing(c -> !Boolean.TRUE.equals(c.getBuiltin())).thenComparing(c -> c.getName() == null ? "" : c.getName()));
        ArrayList<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (RegistryConfig config : configs) {
            out.add(this.view(config));
        }
        return out;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public Map<String, Object> save(Map<String, Object> body) {
        boolean enabled;
        if (body == null) {
            throw new IllegalArgumentException("\u955c\u50cf\u5e93\u914d\u7f6e\u4e0d\u80fd\u4e3a\u7a7a");
        }
        String id = this.text(body.get("id"));
        String type = this.text(body.get("type"));
        String name = this.text(body.get("name"));
        String url = this.text(body.get("url"));
        String username = this.text(body.get("username"));
        String password = this.text(body.get("password"));
        String namespace = this.text(body.get("namespace"));
        Object enabledRaw = body.get("enabled");
        boolean bl = enabled = enabledRaw == null || Boolean.parseBoolean(String.valueOf(enabledRaw));
        if (type.isEmpty()) {
            type = "dockerhub";
        }
        if (!this.providerIndex.containsKey(type)) {
            throw new IllegalArgumentException("\u4e0d\u652f\u6301\u7684\u955c\u50cf\u5e93\u7c7b\u578b: " + type + "\uff0c\u53ef\u7528\u7c7b\u578b: " + String.valueOf(this.providerIndex.keySet()));
        }
        if (name.isEmpty()) {
            name = this.providerIndex.get(type).displayName();
        }
        this.store.lock.lock();
        try {
            boolean created;
            List<RegistryConfig> configs = this.loadAll();
            RegistryConfig target = null;
            for (RegistryConfig config : configs) {
                if (!id.equals(config.getId())) continue;
                target = config;
                break;
            }
            boolean bl2 = created = target == null;
            if (created) {
                target = new RegistryConfig();
                target.setId(id.isEmpty() ? UUID.randomUUID().toString() : id);
                target.setBuiltin(false);
                target.setCreatedAt(RegistryService.now());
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
            target.setUpdatedAt(RegistryService.now());
            if (!password.isEmpty() && !PASSWORD_MASK.equals(password)) {
                target.setPassword(password);
            }
            this.store.write(configs);
            log.info("[docker] {} \u955c\u50cf\u5e93 {} ({})", new Object[]{created ? "\u65b0\u589e" : "\u66f4\u65b0", target.getId(), target.getName()});
            Map<String, Object> map = this.view(target);
            return map;
        }
        finally {
            this.store.lock.unlock();
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public boolean delete(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("\u955c\u50cf\u5e93\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
        }
        this.store.lock.lock();
        try {
            List<RegistryConfig> configs = this.loadAll();
            RegistryConfig target = null;
            for (RegistryConfig config : configs) {
                if (!id.equals(config.getId())) continue;
                target = config;
                break;
            }
            if (target == null) {
                boolean bl = false;
                return bl;
            }
            if (Boolean.TRUE.equals(target.getBuiltin())) {
                throw new IllegalArgumentException("\u5185\u7f6e\u955c\u50cf\u5e93\u4e0d\u53ef\u5220\u9664: " + target.getName());
            }
            configs.remove(target);
            this.store.write(configs);
            boolean bl = true;
            return bl;
        }
        finally {
            this.store.lock.unlock();
        }
    }

    public Map<String, Object> test(String id) {
        RegistryConfig config;
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        try {
            config = this.config(id);
        }
        catch (Exception e) {
            out.put("ok", false);
            out.put("message", e.getMessage());
            return out;
        }
        try {
            boolean ok = this.providerFor(config.getType()).test(config);
            out.put("ok", ok);
            out.put("message", ok ? "\u8fde\u63a5\u6210\u529f" : "\u8fde\u63a5\u5931\u8d25\uff0c\u8bf7\u68c0\u67e5\u5730\u5740\u3001\u51ed\u636e\u4e0e\u7f51\u7edc");
        }
        catch (Exception e) {
            log.warn("[docker] \u955c\u50cf\u5e93\u6d4b\u8bd5\u5f02\u5e38 id={}: {}", (Object)id, (Object)e.getMessage());
            out.put("ok", false);
            out.put("message", "\u8fde\u63a5\u5931\u8d25: " + e.getMessage());
        }
        return out;
    }

    public List<Map<String, Object>> search(String keyword, String registryId, Integer limit) {
        int size;
        String word;
        String string = word = keyword == null ? "" : keyword.trim();
        if (word.length() < 2) {
            return new ArrayList<Map<String, Object>>();
        }
        int n = size = limit == null || limit < 1 ? 25 : Math.min(limit, 100);
        if (registryId != null && !registryId.isBlank()) {
            RegistryConfig config = this.config(registryId);
            if (!config.enabledOrDefault()) {
                throw new IllegalArgumentException("\u955c\u50cf\u5e93\u5df2\u7981\u7528: " + config.getName());
            }
            return this.decorate(config, word, size);
        }
        ArrayList<RegistryConfig> enabled = new ArrayList<RegistryConfig>();
        for (RegistryConfig registryConfig : this.loadAll()) {
            if (!registryConfig.enabledOrDefault()) continue;
            enabled.add(registryConfig);
        }
        ArrayList<CompletableFuture<List>> tasks = new ArrayList<CompletableFuture<List>>();
        for (Object config : enabled) {
            tasks.add(CompletableFuture.supplyAsync(() -> this.lambda$search$0((RegistryConfig)config, word, size), this.searchPool));
        }
        LinkedHashMap<String, Map> linkedHashMap = new LinkedHashMap<String, Map>();
        for (CompletableFuture completableFuture : tasks) {
            try {
                for (Map row2 : (List)completableFuture.join()) {
                    linkedHashMap.putIfAbsent(String.valueOf(row2.get("pullRef")), row2);
                }
            }
            catch (Exception e) {
                log.warn("[docker] \u5e76\u53d1\u68c0\u7d22\u5355\u5e93\u5931\u8d25: {}", (Object)e.getMessage());
            }
        }
        ArrayList<Map<String, Object>> out = new ArrayList<Map<String, Object>>(linkedHashMap.values());
        out.sort(Comparator.comparing(row -> !Boolean.TRUE.equals(row.get("official"))).thenComparing(row -> -((Number)row.getOrDefault("stars", 0)).intValue()));
        return out;
    }

    public List<String> tags(String id, String image) {
        if (image == null || image.isBlank()) {
            throw new IllegalArgumentException("\u955c\u50cf\u540d\u4e0d\u80fd\u4e3a\u7a7a");
        }
        RegistryConfig config = this.config(id);
        return this.providerFor(config.getType()).tags(config, image.trim());
    }

    public List<Map<String, String>> types() {
        ArrayList<Map<String, String>> out = new ArrayList<Map<String, String>>();
        for (DockerRegistryProvider provider : this.providerIndex.values()) {
            LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
            item.put("type", provider.type());
            item.put("displayName", provider.displayName());
            out.add(item);
        }
        return out;
    }

    public String pullRef(String registryId, String image) {
        if (image == null || image.isBlank()) {
            throw new IllegalArgumentException("\u955c\u50cf\u540d\u4e0d\u80fd\u4e3a\u7a7a");
        }
        String name = image.trim();
        if (registryId == null || registryId.isBlank()) {
            return name;
        }
        RegistryConfig config = this.config(registryId);
        if (!config.enabledOrDefault()) {
            throw new IllegalArgumentException("\u955c\u50cf\u5e93\u5df2\u7981\u7528: " + config.getName());
        }
        String ref = this.providerFor(config.getType()).pullRef(config, name);
        return ref == null || ref.isBlank() ? name : ref;
    }

    public RegistryConfig config(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("\u955c\u50cf\u5e93\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
        }
        for (RegistryConfig config : this.loadAll()) {
            if (!id.equals(config.getId())) continue;
            return config;
        }
        throw new IllegalArgumentException("\u955c\u50cf\u5e93\u4e0d\u5b58\u5728: " + id);
    }

    public String loginHost(RegistryConfig config) {
        String host = this.hostOf(config.getUrl());
        return host.isEmpty() ? "docker.io" : host;
    }

    public String hostOf(String url) {
        int slash;
        if (url == null || url.isBlank()) {
            return "";
        }
        String value = url.trim();
        int scheme = value.indexOf("://");
        if (scheme >= 0) {
            value = value.substring(scheme + 3);
        }
        if ((slash = value.indexOf(47)) >= 0) {
            value = value.substring(0, slash);
        }
        if ("hub.docker.com".equals(value = value.trim().toLowerCase()) || "docker.io".equals(value) || "index.docker.io".equals(value) || "registry-1.docker.io".equals(value)) {
            return "";
        }
        return value;
    }

    private DockerRegistryProvider providerFor(String type) {
        DockerRegistryProvider provider = this.providerIndex.get(type);
        if (provider == null) {
            throw new IllegalStateException("\u6ca1\u6709\u53ef\u7528\u7684\u955c\u50cf\u5e93\u5b9e\u73b0\uff0ctype=" + type + "\uff0c\u5df2\u6ce8\u518c: " + String.valueOf(this.providerIndex.keySet()));
        }
        return provider;
    }

    private List<Map<String, Object>> decorate(RegistryConfig config, String word, int size) {
        ArrayList<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        try {
            for (Map<String, Object> row : this.providerFor(config.getType()).search(config, word, size)) {
                LinkedHashMap<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("registryId", config.getId());
                item.put("registryName", config.getName());
                item.put("name", row.getOrDefault("name", ""));
                item.put("description", row.getOrDefault("description", ""));
                item.put("stars", row.getOrDefault("stars", 0));
                item.put("official", row.getOrDefault("official", false));
                item.put("pullRef", row.getOrDefault("pullRef", ""));
                out.add(item);
            }
        }
        catch (Exception e) {
            log.warn("[docker] \u955c\u50cf\u5e93 {} \u68c0\u7d22\u5931\u8d25: {}", (Object)config.getName(), (Object)e.getMessage());
        }
        return out;
    }

    private List<RegistryConfig> loadAll() {
        return this.store.readList(RegistryConfig.class);
    }

    private Map<String, Object> view(RegistryConfig config) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", config.getId());
        out.put("name", config.getName());
        out.put("type", config.getType());
        out.put("url", config.getUrl());
        out.put("username", config.getUsername());
        out.put("namespace", config.getNamespace());
        out.put("enabled", config.enabledOrDefault());
        out.put("builtin", Boolean.TRUE.equals(config.getBuiltin()));
        out.put("hasPassword", StringUtils.isNotEmpty((CharSequence)config.getPassword()));
        return out;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void ensureBuiltin() {
        this.store.lock.lock();
        try {
            List<RegistryConfig> configs = this.loadAll();
            for (RegistryConfig config : configs) {
                if (!"dockerhub".equals(config.getId())) continue;
                return;
            }
            RegistryConfig builtin = new RegistryConfig();
            builtin.setId("dockerhub");
            builtin.setName("Docker Hub");
            builtin.setType("dockerhub");
            builtin.setUrl("https://hub.docker.com");
            builtin.setEnabled(true);
            builtin.setBuiltin(true);
            builtin.setCreatedAt(RegistryService.now());
            builtin.setUpdatedAt(RegistryService.now());
            configs.add(0, builtin);
            this.store.write(configs);
            log.info("[docker] \u5df2\u521d\u59cb\u5316\u5185\u7f6e\u955c\u50cf\u5e93 Docker Hub");
        }
        catch (Exception e) {
            log.warn("[docker] \u521d\u59cb\u5316\u5185\u7f6e\u955c\u50cf\u5e93\u5931\u8d25: {}", (Object)e.getMessage());
        }
        finally {
            this.store.lock.unlock();
        }
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    public static String now() {
        return Instant.now().toString();
    }

    private /* synthetic */ List lambda$search$0(RegistryConfig config, String word, int size) {
        return this.decorate(config, word, size);
    }
}

