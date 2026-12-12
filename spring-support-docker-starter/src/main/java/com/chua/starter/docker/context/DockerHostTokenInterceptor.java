package com.chua.starter.docker.context;

import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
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
public class DockerHostTokenInterceptor implements HandlerInterceptor {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(DockerHostTokenInterceptor.class);
   private final DockerHostContextCodec hostContextCodec;
   private final DockerHostContextCache hostContextCache;
   private final ObjectProvider<AuthService> authServiceProvider;

   public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
      Long hostId = this.resolveHostId(request);
      if (hostId == null) {
         return true;
      } else {
         try {
            DockerHostContext context = this.hostContextCodec.verify(request.getHeader("X-Docker-Host-Token"));
            if (!hostId.equals(context.hostId())) {
               throw new DockerHostTokenInterceptor.ForbiddenException("主机上下文与请求主机不一致");
            } else {
               this.verifyUser(context);
               this.hostContextCache.put(context);
               return true;
            }
         } catch (DockerHostContextException var6) {
            this.writeError(response, 401, var6.getMessage());
            return false;
         } catch (DockerHostTokenInterceptor.ForbiddenException var7) {
            this.writeError(response, 403, var7.getMessage());
            return false;
         }
      }
   }

   private Long resolveHostId(HttpServletRequest request) {
      if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables) {
         Object value = variables.get("hostId");
         if (value != null) {
            return this.parseLong(String.valueOf(value));
         }
      }

      String uri = request.getRequestURI();
      String prefix = "/ms/server/docker/";
      if (uri != null && uri.startsWith(prefix)) {
         int slash = uri.indexOf(47, prefix.length());
         String segment = slash < 0 ? uri.substring(prefix.length()) : uri.substring(prefix.length(), slash);
         return this.parseLong(segment);
      } else {
         return null;
      }
   }

   private Long parseLong(String raw) {
      try {
         return raw != null && !raw.isBlank() ? Long.valueOf(raw.trim()) : null;
      } catch (NumberFormatException var3) {
         return null;
      }
   }

   private void verifyUser(DockerHostContext context) {
      AuthService authService = (AuthService)this.authServiceProvider.getIfAvailable();
      if (authService != null) {
         String tokenUser = context.userId();
         if (tokenUser != null && !tokenUser.isBlank()) {
            CurrentUser user = authService.getCurrentUser();
            String current = user == null ? null : user.getUserId();
            if (current == null || current.isBlank() || "0".equals(current)) {
               throw new DockerHostTokenInterceptor.ForbiddenException("请先登录后再管理 Docker 主机");
            } else if (!tokenUser.equals(current)) {
               throw new DockerHostTokenInterceptor.ForbiddenException("主机上下文不属于当前登录用户，请刷新页面后重试");
            }
         }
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
   public DockerHostTokenInterceptor(
      final DockerHostContextCodec hostContextCodec, final DockerHostContextCache hostContextCache, final ObjectProvider<AuthService> authServiceProvider
   ) {
      this.hostContextCodec = hostContextCodec;
      this.hostContextCache = hostContextCache;
      this.authServiceProvider = authServiceProvider;
   }

   private static final class ForbiddenException extends RuntimeException {
      private static final long serialVersionUID = 1L;

      private ForbiddenException(String message) {
         super(message);
      }
   }
}
