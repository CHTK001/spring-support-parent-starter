/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.databind.JsonNode
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Component
 */
package com.chua.starter.docker.spi.impl;

import com.chua.starter.docker.spi.DockerRegistryProvider;
import com.chua.starter.docker.spi.RegistryConfig;
import com.chua.starter.docker.spi.impl.RegistryHttp;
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
public class GenericV2RegistryProvider
implements DockerRegistryProvider {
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
        return "\u901a\u7528 Registry v2";
    }

    @Override
    public List<Map<String, Object>> search(RegistryConfig cfg, String keyword, int limit) {
        String base = this.base(cfg);
        if (base.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        int size = Math.min(500, Math.max(1, limit) * 10);
        String word = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/_catalog?n=" + size, cfg, "application/json");
            if (!result.ok()) {
                log.warn("[docker] Registry \u76ee\u5f55\u67e5\u8be2\u5931\u8d25 status={} url={}", (Object)result.status(), (Object)base);
                return new ArrayList<Map<String, Object>>();
            }
            JsonNode root = this.objectMapper.readTree(result.body());
            ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
            for (JsonNode item : root.path("repositories")) {
                String name = item.asText("");
                if (name.isEmpty() || !word.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(word)) continue;
                LinkedHashMap<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("name", name);
                row.put("description", "");
                row.put("stars", 0);
                row.put("official", false);
                row.put("pullRef", this.pullRef(cfg, name));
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
            log.warn("[docker] Registry \u76ee\u5f55\u67e5\u8be2\u5f02\u5e38 url={}: {}", (Object)base, (Object)e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    @Override
    public List<String> tags(RegistryConfig cfg, String image) {
        String base = this.base(cfg);
        String name = this.normalize(image);
        if (base.isEmpty() || name.isEmpty()) {
            return new ArrayList<String>();
        }
        try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/" + name + "/tags/list", cfg, "application/json");
            if (!result.ok()) {
                log.warn("[docker] Registry \u6807\u7b7e\u67e5\u8be2\u5931\u8d25 status={} image={}", (Object)result.status(), (Object)image);
                return new ArrayList<String>();
            }
            JsonNode root = this.objectMapper.readTree(result.body());
            ArrayList<String> tags = new ArrayList<String>();
            for (JsonNode item : root.path("tags")) {
                String tag = item.asText("");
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
            log.warn("[docker] Registry \u6807\u7b7e\u67e5\u8be2\u5f02\u5e38 image={}: {}", (Object)image, (Object)e.getMessage());
            return new ArrayList<String>();
        }
    }

    @Override
    public String pullRef(RegistryConfig cfg, String image) {
        String name = this.normalize(image);
        if (name.isEmpty() || cfg == null) {
            return name;
        }
        String host = RegistryHttp.host(cfg.getUrl());
        if (host.isEmpty()) {
            return name;
        }
        return host + "/" + name;
    }

    @Override
    public boolean test(RegistryConfig cfg) {
        String base = this.base(cfg);
        if (base.isEmpty()) {
            return false;
        }
        try {
            RegistryHttp.Result result = RegistryHttp.get(base + "/", cfg, "application/json");
            return result.ok() || result.status() == 401 || result.status() == 403;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        catch (Exception e) {
            log.warn("[docker] Registry \u8fde\u901a\u6027\u6d4b\u8bd5\u5931\u8d25: {}", (Object)e.getMessage());
            return false;
        }
    }

    private String base(RegistryConfig cfg) {
        if (cfg == null || !RegistryHttp.hasText(cfg.getUrl())) {
            return "";
        }
        Object url = cfg.getUrl().trim();
        if (!((String)url).startsWith("http://") && !((String)url).startsWith("https://")) {
            url = "https://" + (String)url;
        }
        while (((String)url).endsWith("/")) {
            url = ((String)url).substring(0, ((String)url).length() - 1);
        }
        if (!((String)url).endsWith("/v2")) {
            url = (String)url + "/v2";
        }
        return url;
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
        return value;
    }
}

