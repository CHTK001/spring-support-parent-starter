package com.chua.starter.docker.spi.impl;

import com.chua.starter.docker.spi.RegistryConfig;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;

final class RegistryHttp {
   private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5L);
   static final Duration READ_TIMEOUT = Duration.ofSeconds(8L);
   private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(Redirect.NORMAL).build();

   private RegistryHttp() {
   }

   static RegistryHttp.Result get(String url, RegistryConfig cfg, String accept) throws IOException, InterruptedException {
      Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(READ_TIMEOUT).header("Accept", accept == null ? "application/json" : accept).GET();
      if (cfg != null && hasText(cfg.getUsername())) {
         String raw = cfg.getUsername() + ":" + (cfg.getPassword() == null ? "" : cfg.getPassword());
         builder.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
      }

      HttpResponse<String> response = CLIENT.send(builder.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
      return new RegistryHttp.Result(response.statusCode(), response.body());
   }

   static String host(String url) {
      if (!hasText(url)) {
         return "";
      } else {
         String value = url.trim();
         int scheme = value.indexOf("://");
         if (scheme >= 0) {
            value = value.substring(scheme + 3);
         }

         int slash = value.indexOf(47);
         if (slash >= 0) {
            value = value.substring(0, slash);
         }

         value = value.trim().toLowerCase(Locale.ROOT);
         return !value.isEmpty()
               && !"hub.docker.com".equals(value)
               && !"docker.io".equals(value)
               && !"index.docker.io".equals(value)
               && !"registry-1.docker.io".equals(value)
            ? value
            : "";
      }
   }

   static String encode(String value) {
      return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
   }

   static boolean hasText(String value) {
      return value != null && !value.isBlank();
   }

   static record Result(int status, String body) {
      boolean ok() {
         return this.status >= 200 && this.status < 300;
      }
   }
}
