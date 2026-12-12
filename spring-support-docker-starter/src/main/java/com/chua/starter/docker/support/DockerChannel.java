/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.springframework.http.MediaType
 *  org.springframework.web.servlet.mvc.method.annotation.SseEmitter
 */
package com.chua.starter.docker.support;

import com.chua.starter.docker.support.DockerEngineClient;
import com.chua.starter.docker.support.DockerHostContext;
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
    public static final String EXEC_UNSUPPORTED_MESSAGE = "\u5f53\u524d\u4e3b\u673a Docker \u4e3a API \u901a\u9053\uff0c\u6682\u4e0d\u652f\u6301\u8fdb\u5165\u5bb9\u5668\uff1b\u8bf7\u5c06\u8be5\u4e3b\u673a Docker \u901a\u9053\u5207\u6362\u4e3a CMD \u540e\u91cd\u8bd5";

    private DockerChannel() {
    }

    public static boolean isApiMode(DockerHostContext host) {
        return host != null && host.isApiMode();
    }

    public static String apiUrl(DockerHostContext host) {
        Object url;
        Object object = url = host == null ? null : host.dockerApiUrl();
        if (url == null || ((String)url).isBlank()) {
            url = "http://" + (host == null ? "127.0.0.1" : host.address()) + ":2375";
        }
        return url;
    }

    public static DockerEngineClient client(DockerHostContext host) {
        return new DockerEngineClient(DockerChannel.apiUrl(host));
    }

    public static void streamLogsViaApi(DockerEngineClient client, SseEmitter emitter, String sessionId, String containerId, Integer tail, Consumer<String> errorLogger) {
        int lines = tail == null || tail < 1 ? 100 : tail;
        try {
            InputStream in = client.streamLogs(containerId, lines);
            emitter.send(SseEmitter.event().name("session").data((Object)sessionId, MediaType.TEXT_PLAIN));
            Runnable cleanup = () -> {
                try {
                    in.close();
                }
                catch (Exception exception) {
                    // empty catch block
                }
            };
            emitter.onCompletion(cleanup);
            emitter.onTimeout(cleanup);
            emitter.onError(e -> cleanup.run());
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));){
                String line;
                while ((line = reader.readLine()) != null) {
                    emitter.send(SseEmitter.event().name("log").data((Object)line, MediaType.TEXT_PLAIN));
                }
            }
            emitter.complete();
        }
        catch (Exception e2) {
            if (errorLogger != null) {
                errorLogger.accept(e2.getMessage());
            }
            try {
                emitter.send(SseEmitter.event().name("error").data((Object)("\u65e5\u5fd7\u6d41\u542f\u52a8\u5931\u8d25: " + e2.getMessage()), MediaType.TEXT_PLAIN));
            }
            catch (Exception exception) {
                // empty catch block
            }
            emitter.complete();
        }
    }
}

