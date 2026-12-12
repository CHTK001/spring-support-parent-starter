/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.starter.common.support.oauth.AuthService
 *  com.chua.starter.common.support.oauth.CurrentUser
 *  jakarta.servlet.http.HttpServletRequest
 *  jakarta.servlet.http.HttpServletResponse
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.beans.factory.ObjectProvider
 *  org.springframework.stereotype.Component
 *  org.springframework.web.servlet.HandlerInterceptor
 *  org.springframework.web.servlet.HandlerMapping
 */
package com.chua.starter.docker.context;

import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.docker.context.DockerHostContextCache;
import com.chua.starter.docker.support.DockerHostContext;
import com.chua.starter.docker.support.DockerHostContextCodec;
import com.chua.starter.docker.support.DockerHostContextException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class DockerHostTokenInterceptor
implements HandlerInterceptor {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(DockerHostTokenInterceptor.class);
    private final DockerHostContextCodec hostContextCodec;
    private final DockerHostContextCache hostContextCache;
    private final ObjectProvider<AuthService> authServiceProvider;

    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        Long hostId = this.resolveHostId(request);
        if (hostId == null) {
            return true;
        }
        try {
            DockerHostContext context = this.hostContextCodec.verify(request.getHeader("X-Docker-Host-Token"));
            if (!hostId.equals(context.hostId())) {
                throw new ForbiddenException("\u4e3b\u673a\u4e0a\u4e0b\u6587\u4e0e\u8bf7\u6c42\u4e3b\u673a\u4e0d\u4e00\u81f4");
            }
            this.verifyUser(context);
            this.hostContextCache.put(context);
            return true;
        }
        catch (DockerHostContextException e) {
            this.writeError(response, 401, e.getMessage());
            return false;
        }
        catch (ForbiddenException e) {
            this.writeError(response, 403, e.getMessage());
            return false;
        }
    }

    private Long resolveHostId(HttpServletRequest request) {
        Map variables;
        Object value;
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (attribute instanceof Map && (value = (variables = (Map)attribute).get("hostId")) != null) {
            return this.parseLong(String.valueOf(value));
        }
        String uri = request.getRequestURI();
        String prefix = "/ms/server/docker/";
        if (uri != null && uri.startsWith(prefix)) {
            int slash = uri.indexOf(47, prefix.length());
            String segment = slash < 0 ? uri.substring(prefix.length()) : uri.substring(prefix.length(), slash);
            return this.parseLong(segment);
        }
        return null;
    }

    private Long parseLong(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : Long.valueOf(raw.trim());
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private void verifyUser(DockerHostContext context) {
        String current;
        AuthService authService = (AuthService)this.authServiceProvider.getIfAvailable();
        if (authService == null) {
            return;
        }
        String tokenUser = context.userId();
        if (tokenUser == null || tokenUser.isBlank()) {
            return;
        }
        CurrentUser user = authService.getCurrentUser();
        String string = current = user == null ? null : user.getUserId();
        if (current == null || current.isBlank() || "0".equals(current)) {
            throw new ForbiddenException("\u8bf7\u5148\u767b\u5f55\u540e\u518d\u7ba1\u7406 Docker \u4e3b\u673a");
        }
        if (!tokenUser.equals(current)) {
            throw new ForbiddenException("\u4e3b\u673a\u4e0a\u4e0b\u6587\u4e0d\u5c5e\u4e8e\u5f53\u524d\u767b\u5f55\u7528\u6237\uff0c\u8bf7\u5237\u65b0\u9875\u9762\u540e\u91cd\u8bd5");
        }
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        String body = message == null ? "" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"code\":\"" + status + "\",\"success\":false,\"message\":\"" + body + "\"}");
    }

    @Generated
    public DockerHostTokenInterceptor(DockerHostContextCodec hostContextCodec, DockerHostContextCache hostContextCache, ObjectProvider<AuthService> authServiceProvider) {
        this.hostContextCodec = hostContextCodec;
        this.hostContextCache = hostContextCache;
        this.authServiceProvider = authServiceProvider;
    }

    private static final class ForbiddenException
    extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private ForbiddenException(String message) {
            super(message);
        }
    }
}

