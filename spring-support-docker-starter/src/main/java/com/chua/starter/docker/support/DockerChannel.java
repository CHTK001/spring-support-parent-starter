package com.chua.starter.docker.support;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public final class DockerChannel {
   public static final String MODE_CMD = "CMD";
   public static final String MODE_API = "API";
   public static final String EXEC_UNSUPPORTED_MESSAGE = "当前主机 Docker 为 API 通道，暂不支持进入容器；请将该主机 Docker 通道切换为 CMD 后重试";

   private DockerChannel() {
   }

   public static boolean isApiMode(DockerHostContext host) {
      return host != null && host.isApiMode();
   }

   public static String apiUrl(DockerHostContext host) {
      String url = host == null ? null : host.dockerApiUrl();
      if (url == null || url.isBlank()) {
         url = "http://" + (host == null ? "127.0.0.1" : host.address()) + ":2375";
      }

      return url;
   }

   public static DockerEngineClient client(DockerHostContext host) {
      return new DockerEngineClient(apiUrl(host));
   }

   public static void streamLogsViaApi(
      DockerEngineClient client, SseEmitter emitter, String sessionId, String containerId, Integer tail, Consumer<String> errorLogger
   ) {
      int lines = tail != null && tail >= 1 ? tail : 100;

      try {
         InputStream in = client.streamLogs(containerId, lines);
         emitter.send(SseEmitter.event().name("session").data(sessionId, MediaType.TEXT_PLAIN));
         Runnable cleanup = () -> {
            try {
               in.close();
            } catch (Exception var2) {
            }
         };
         emitter.onCompletion(cleanup);
         emitter.onTimeout(cleanup);
         emitter.onError(ex -> cleanup.run());

         String line;
         try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            while ((line = reader.readLine()) != null) {
               emitter.send(SseEmitter.event().name("log").data(line, MediaType.TEXT_PLAIN));
            }
         }

         emitter.complete();
      } catch (Exception var15) {
         Exception e = var15;
         if (errorLogger != null) {
            errorLogger.accept(var15.getMessage());
         }

         try {
            emitter.send(SseEmitter.event().name("error").data("日志流启动失败: " + e.getMessage(), MediaType.TEXT_PLAIN));
         } catch (Exception var12) {
         }

         emitter.complete();
      }
   }
}
