/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.utils.StringUtils
 *  com.fasterxml.jackson.databind.JsonNode
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Component
 */
package com.chua.starter.docker.spi.impl;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.chua.starter.docker.spi.impl.RegistryHttp;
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
public class DockerHubRegistryProvider
implements DockerRegistryProvider {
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
        String word;
        String string = word = keyword == null ? "" : keyword.trim();
        if (word.length() < 2) {
            return new ArrayList<Map<String, Object>>();
        }
        String url = "https://hub.docker.com/v2/search/repositories/?query=" + RegistryHttp.encode(word) + "&page_size=" + Math.max(1, limit);
        try {
            RegistryHttp.Result result = RegistryHttp.get(url, cfg, "application/json");
            if (!result.ok()) {
                log.warn("[docker] Docker Hub \u68c0\u7d22\u5931\u8d25 status={}", (Object)result.status());
                return new ArrayList<Map<String, Object>>();
            }
            JsonNode root = this.objectMapper.readTree(result.body());
            ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
            for (JsonNode item : root.path("results")) {
                String repo = item.path("repo_name").asText("");
                if (repo.isEmpty()) continue;
                LinkedHashMap<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("name", repo);
                row.put("description", item.path("short_description").asText(""));
                row.put("stars", item.path("star_count").asInt(0));
                row.put("official", item.path("is_official").asBoolean(false));
                row.put("pullRef", this.pullRef(cfg, repo));
                list.add(row);
                if (list.size() < limit) continue;
                break;
            }
            return list;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ArrayList<Map<String, Object>>();
        }
        catch (Exception e) {
            log.warn("[docker] Docker Hub \u68c0\u7d22\u5f02\u5e38: {}", (Object)e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    @Override
    public List<String> tags(RegistryConfig cfg, String image) {
        String name = this.normalize(image);
        if (name.isEmpty()) {
            return new ArrayList<String>();
        }
        String namespace = cfg == null || !RegistryHttp.hasText(cfg.getNamespace()) ? null : cfg.getNamespace().trim();
        int slash = name.indexOf(47);
        if (slash > 0) {
            namespace = name.substring(0, slash);
            name = name.substring(slash + 1);
        }
        String repo = (StringUtils.isEmpty((CharSequence)namespace) ? LIBRARY : namespace) + "/" + name;
        String url = "https://hub.docker.com/v2/repositories/" + repo + "/tags?page_size=100";
        try {
            RegistryHttp.Result result = RegistryHttp.get(url, cfg, "application/json");
            if (!result.ok()) {
                log.warn("[docker] Docker Hub \u6807\u7b7e\u67e5\u8be2\u5931\u8d25 status={} image={}", (Object)result.status(), (Object)image);
                return new ArrayList<String>();
            }
            JsonNode root = this.objectMapper.readTree(result.body());
            ArrayList<String> tags = new ArrayList<String>();
            for (JsonNode item : root.path("results")) {
                String tag = item.path("name").asText("");
                if (tag.isEmpty()) continue;
                tags.add(tag);
            }
            return tags;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ArrayList<String>();
        }
        catch (Exception e) {
            log.warn("[docker] Docker Hub \u6807\u7b7e\u67e5\u8be2\u5f02\u5e38 image={}: {}", (Object)image, (Object)e.getMessage());
            return new ArrayList<String>();
        }
    }

    @Override
    public String pullRef(RegistryConfig cfg, String image) {
        Object name = this.normalize(image);
        if (((String)name).isEmpty()) {
            return "";
        }
        if (cfg != null && RegistryHttp.hasText(cfg.getNamespace()) && !((String)name).contains("/")) {
            name = cfg.getNamespace().trim() + "/" + (String)name;
        }
        String host = cfg == null ? "" : RegistryHttp.host(cfg.getUrl());
        return host.isEmpty() ? name : host + "/" + (String)name;
    }

    @Override
    public boolean test(RegistryConfig cfg) {
        try {
            RegistryHttp.Result result = RegistryHttp.get("https://hub.docker.com/v2/repositories/library/nginx/", cfg, "application/json");
            return result.ok();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        catch (Exception e) {
            log.warn("[docker] Docker Hub \u8fde\u901a\u6027\u6d4b\u8bd5\u5931\u8d25: {}", (Object)e.getMessage());
            return false;
        }
    }

    private String normalize(String image) {
        if (image == null) {
            return "";
        }
        String value = image.trim();
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        for (String prefix : List.of("docker.io/", "index.docker.io/", "registry-1.docker.io/", "hub.docker.com/")) {
            if (!value.startsWith(prefix)) continue;
            value = value.substring(prefix.length());
        }
        return value;
    }
}

