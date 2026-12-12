/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.spi.impl;

import com.chua.starter.docker.spi.RegistryConfig;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;

final class RegistryHttp {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5L);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(8L);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build();

    private RegistryHttp() {
    }

    static Result get(String url, RegistryConfig cfg, String accept) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(READ_TIMEOUT).header("Accept", accept == null ? "application/json" : accept).GET();
        if (cfg != null && RegistryHttp.hasText(cfg.getUsername())) {
            String raw = cfg.getUsername() + ":" + (cfg.getPassword() == null ? "" : cfg.getPassword());
            builder.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
        }
        HttpResponse<String> response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Result(response.statusCode(), response.body());
    }

    static String host(String url) {
        int slash;
        if (!RegistryHttp.hasText(url)) {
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
        if ((value = value.trim().toLowerCase(Locale.ROOT)).isEmpty() || "hub.docker.com".equals(value) || "docker.io".equals(value) || "index.docker.io".equals(value) || "registry-1.docker.io".equals(value)) {
            return "";
        }
        return value;
    }

    static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    record Result(int status, String body) {
        boolean ok() {
            return this.status >= 200 && this.status < 300;
        }
    }
}

