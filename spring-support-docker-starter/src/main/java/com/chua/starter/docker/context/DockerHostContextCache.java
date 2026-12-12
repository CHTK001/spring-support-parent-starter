package com.chua.starter.docker.context;

import com.chua.starter.docker.support.DockerHostContext;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DockerHostContextCache {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(DockerHostContextCache.class);
   private static final int MAX_ENTRIES = 256;
   private final Map<Long, DockerHostContext> contexts = new ConcurrentHashMap<>();

   public void put(DockerHostContext context) {
      if (context != null && context.hostId() != null) {
         if (this.contexts.size() > 256) {
            this.evictExpired();
         }

         this.contexts.put(context.hostId(), context);
      }
   }

   public DockerHostContext require(Long hostId) {
      DockerHostContext context = hostId == null ? null : this.contexts.get(hostId);
      if (context == null) {
         throw new IllegalStateException("主机上下文不存在或已失效，请刷新 Docker 页面后重试");
      } else if (context.expiresAt() <= System.currentTimeMillis()) {
         this.contexts.remove(hostId);
         throw new IllegalStateException("主机上下文已过期，请刷新 Docker 页面后重试");
      } else {
         return context;
      }
   }

   public void evictExpired() {
      long now = System.currentTimeMillis();
      this.contexts.entrySet().removeIf(entry -> entry.getValue() == null || entry.getValue().expiresAt() <= now);
   }

   public void evict(Long hostId) {
      if (hostId != null) {
         this.contexts.remove(hostId);
      }
   }
}
