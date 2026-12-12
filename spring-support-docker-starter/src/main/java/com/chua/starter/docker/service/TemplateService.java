/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.utils.CollectionUtils
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Service
 */
package com.chua.starter.docker.service;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.docker.DockerCreateRequest;
import com.chua.starter.docker.model.DockerTemplate;
import com.chua.starter.docker.service.JsonFileStore;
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
        templates.sort(Comparator.comparing(t -> t.getUpdatedAt() == null ? "" : t.getUpdatedAt()).reversed());
        return templates;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public DockerTemplate save(DockerTemplate template) {
        if (template == null) {
            throw new IllegalArgumentException("\u6a21\u677f\u4e0d\u80fd\u4e3a\u7a7a");
        }
        if (template.getImage() == null || template.getImage().isBlank()) {
            throw new IllegalArgumentException("\u6a21\u677f\u955c\u50cf\u4e0d\u80fd\u4e3a\u7a7a");
        }
        this.store.lock.lock();
        try {
            List<DockerTemplate> templates = this.store.readList(DockerTemplate.class);
            String now = Instant.now().toString();
            DockerTemplate target = null;
            if (template.getId() != null && !template.getId().isBlank()) {
                for (DockerTemplate item : templates) {
                    if (!template.getId().equals(item.getId())) continue;
                    target = item;
                    break;
                }
            }
            if (target == null) {
                target = new DockerTemplate();
                target.setId(template.getId() == null || template.getId().isBlank() ? UUID.randomUUID().toString() : template.getId());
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
            DockerTemplate dockerTemplate = target;
            return dockerTemplate;
        }
        finally {
            this.store.lock.unlock();
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public boolean delete(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("\u6a21\u677f\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
        }
        this.store.lock.lock();
        try {
            List<DockerTemplate> templates = this.store.readList(DockerTemplate.class);
            boolean removed = templates.removeIf(item -> id.equals(item.getId()));
            if (removed) {
                this.store.write(templates);
            }
            boolean bl = removed;
            return bl;
        }
        finally {
            this.store.lock.unlock();
        }
    }

    public DockerTemplate get(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (DockerTemplate template : this.store.readList(DockerTemplate.class)) {
            if (!id.equals(template.getId())) continue;
            return template;
        }
        return null;
    }

    public void fill(DockerCreateRequest request) {
        if (request == null || request.getTemplateId() == null || request.getTemplateId().isBlank()) {
            return;
        }
        DockerTemplate template = this.get(request.getTemplateId().trim());
        if (template == null) {
            throw new IllegalArgumentException("\u6a21\u677f\u4e0d\u5b58\u5728: " + request.getTemplateId());
        }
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
        log.debug("[docker] \u5df2\u5e94\u7528\u6a21\u677f {} \u56de\u586b\u521b\u5efa\u8bf7\u6c42", (Object)template.getId());
    }

    private List<String> copy(List<String> value) {
        return value == null ? null : new ArrayList<String>(value);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

