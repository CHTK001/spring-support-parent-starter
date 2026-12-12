package com.chua.starter.docker.service;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.docker.DockerCreateRequest;
import com.chua.starter.docker.model.DockerTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class TemplateService {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(TemplateService.class);
   private final ObjectMapper objectMapper = new ObjectMapper();
   private final JsonFileStore store = new JsonFileStore(Paths.get(System.getProperty("user.home"), ".monitor", "docker", "templates.json"), this.objectMapper);

   public List<DockerTemplate> list() {
      List<DockerTemplate> templates = this.store.readList(DockerTemplate.class);
      templates.sort(Comparator.<DockerTemplate, String>comparing(t -> t.getUpdatedAt() == null ? "" : t.getUpdatedAt()).reversed());
      return templates;
   }

   public DockerTemplate save(DockerTemplate template) {
      if (template == null) {
         throw new IllegalArgumentException("模板不能为空");
      } else if (template.getImage() != null && !template.getImage().isBlank()) {
         this.store.lock.lock();

         DockerTemplate var10;
         try {
            List<DockerTemplate> templates = this.store.readList(DockerTemplate.class);
            String now = Instant.now().toString();
            DockerTemplate target = null;
            if (template.getId() != null && !template.getId().isBlank()) {
               for (DockerTemplate item : templates) {
                  if (template.getId().equals(item.getId())) {
                     target = item;
                     break;
                  }
               }
            }

            if (target == null) {
               target = new DockerTemplate();
               target.setId(template.getId() != null && !template.getId().isBlank() ? template.getId() : UUID.randomUUID().toString());
               target.setCreatedAt(now);
               templates.add(target);
            }

            if (template.getName() == null || template.getName().isBlank()) {
               template.setName(template.getImage().trim());
            }

            target.setName(template.getName().trim());
            target.setDescription(template.getDescription());
            target.setImage(template.getImage().trim());
            target.setRegistryId(template.getRegistryId());
            target.setCommand(template.getCommand());
            target.setPorts(template.getPorts());
            target.setEnv(template.getEnv());
            target.setVolumes(template.getVolumes());
            target.setNetwork(template.getNetwork());
            target.setRestartPolicy(template.getRestartPolicy());
            target.setPull(template.getPull());
            target.setUpdatedAt(now);
            this.store.write(templates);
            var10 = target;
         } finally {
            this.store.lock.unlock();
         }

         return var10;
      } else {
         throw new IllegalArgumentException("模板镜像不能为空");
      }
   }

   public boolean delete(String id) {
      if (id != null && !id.isBlank()) {
         this.store.lock.lock();

         boolean var4;
         try {
            List<DockerTemplate> templates = this.store.readList(DockerTemplate.class);
            boolean removed = templates.removeIf(item -> id.equals(item.getId()));
            if (removed) {
               this.store.write(templates);
            }

            var4 = removed;
         } finally {
            this.store.lock.unlock();
         }

         return var4;
      } else {
         throw new IllegalArgumentException("模板标识不能为空");
      }
   }

   public DockerTemplate get(String id) {
      if (id != null && !id.isBlank()) {
         for (DockerTemplate template : this.store.readList(DockerTemplate.class)) {
            if (id.equals(template.getId())) {
               return template;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public void fill(DockerCreateRequest request) {
      if (request != null && request.getTemplateId() != null && !request.getTemplateId().isBlank()) {
         DockerTemplate template = this.get(request.getTemplateId().trim());
         if (template == null) {
            throw new IllegalArgumentException("模板不存在: " + request.getTemplateId());
         } else {
            if (this.isBlank(request.getImage())) {
               request.setImage(template.getImage());
            }

            if (this.isBlank(request.getRegistryId())) {
               request.setRegistryId(template.getRegistryId());
            }

            if (this.isBlank(request.getCommand())) {
               request.setCommand(template.getCommand());
            }

            if (CollectionUtils.isEmpty(request.getPorts())) {
               request.setPorts(this.copy(template.getPorts()));
            }

            if (CollectionUtils.isEmpty(request.getEnv())) {
               request.setEnv(this.copy(template.getEnv()));
            }

            if (CollectionUtils.isEmpty(request.getVolumes())) {
               request.setVolumes(this.copy(template.getVolumes()));
            }

            if (this.isBlank(request.getNetwork())) {
               request.setNetwork(template.getNetwork());
            }

            if (this.isBlank(request.getRestartPolicy())) {
               request.setRestartPolicy(template.getRestartPolicy());
            }

            if (request.getPull() == null) {
               request.setPull(template.getPull());
            }

            log.debug("[docker] 已应用模板 {} 回填创建请求", template.getId());
         }
      }
   }

   private List<String> copy(List<String> value) {
      return value == null ? null : new ArrayList<>(value);
   }

   private boolean isBlank(String value) {
      return value == null || value.isBlank();
   }
}
