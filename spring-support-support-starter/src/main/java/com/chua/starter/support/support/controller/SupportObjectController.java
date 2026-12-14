package com.chua.starter.support.support.controller;

import com.chua.support.support.client.SupportObjectClient;
import com.chua.support.support.client.SupportObjectStatus;
import com.chua.support.support.protocol.SupportManifest;
import com.chua.support.support.spi.SupportPayloadStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 认证对象分发只读管理面（+ 单对象手动刷新）。
 *
 * <p>端点只映射底座已有真实状态：客户端状态来自 `SupportObjectClient` 快照，
 * 服务端清单来自 `SupportPayloadStore` 当前代。不提供下线/删除写操作，
 * 避免在无审计与权限口径时扩大破坏面。路径与宿主既有管理风格一致：`/v1/support/**`。</p>
 */
@RestController
@RequestMapping("/v1/support")
@ConditionalOnProperty(prefix = "plugin.support", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupportObjectController {

    private final ObjectProvider<SupportObjectClient> client;
    private final ObjectProvider<SupportPayloadStore> store;

    public SupportObjectController(ObjectProvider<SupportObjectClient> client,
                                   ObjectProvider<SupportPayloadStore> store) {
        this.client = client;
        this.store = store;
    }

    /** 对象列表：客户端已登记状态 + 服务端当前清单摘要合并视图。 */
    @GetMapping("/objects")
    public List<Map<String, Object>> objects() {
        SupportObjectClient holder = client.getIfAvailable();
        SupportPayloadStore payload = store.getIfAvailable();
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        if (holder != null) {
            ids.addAll(holder.registeredObjectIds());
        }
        if (payload != null) {
            ids.addAll(payload.objectIds());
        }
        return ids.stream()
                .sorted()
                .map(id -> view(id, holder, payload))
                .toList();
    }

    /** 单对象详情：状态与当前清单摘要。 */
    @GetMapping("/objects/{objectId}")
    public Map<String, Object> object(@PathVariable String objectId) {
        SupportObjectClient holder = client.getIfAvailable();
        SupportPayloadStore payload = store.getIfAvailable();
        boolean known = (holder != null && holder.registeredObjectIds().contains(objectId))
                || (payload != null && payload.manifest(objectId, payload.current(objectId) == null ? 0 : payload.current(objectId).version()) != null)
                || (payload != null && payload.current(objectId) != null);
        if (!known) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "object not found: " + objectId);
        }
        return view(objectId, holder, payload);
    }

    /** 手动刷新单个已登记对象（同步拉一轮），返回刷新后状态。 */
    @PostMapping("/objects/{objectId}/refresh")
    public Map<String, Object> refresh(@PathVariable String objectId) {
        SupportObjectClient holder = client.getIfAvailable();
        if (holder == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "support client not available");
        }
        if (!holder.registeredObjectIds().contains(objectId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "object not registered: " + objectId);
        }
        if (!holder.refresh(objectId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a poll is already in progress: " + objectId);
        }
        return view(objectId, holder, store.getIfAvailable());
    }

    private Map<String, Object> view(String objectId, SupportObjectClient holder, SupportPayloadStore payload) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("objectId", objectId);
        SupportObjectStatus status = holder == null ? null : holder.status(objectId);
        if (status != null) {
            row.put("marker", status.markerName());
            row.put("currentVersion", status.currentVersion());
            row.put("instancePresent", status.instancePresent());
            row.put("consecutiveFailures", status.consecutiveFailures());
            row.put("lastSuccessAt", status.lastSuccessAt());
            row.put("lastFailureAt", status.lastFailureAt());
            row.put("lastError", status.lastError());
            row.put("nextRetryAt", status.nextRetryAt());
        }
        SupportManifest manifest = payload == null ? null : payload.current(objectId);
        if (manifest != null) {
            row.put("registeredOnServer", true);
            row.put("serverVersion", manifest.version());
            row.put("sourceLength", manifest.sourceLength());
            row.put("fragmentCount", manifest.fragmentCount());
            row.put("fragmentSize", manifest.fragmentSize());
            row.put("sourceSha256", manifest.sourceSha256());
            row.put("issuedAt", manifest.issuedAt());
            row.put("versions", payload.versions(objectId).stream().map(SupportManifest::version).toList());
        } else {
            row.put("registeredOnServer", false);
        }
        return row;
    }
}
