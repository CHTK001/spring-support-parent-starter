package com.chua.starter.scatter.support.event;

import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.discovery.Event;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 成员变更事件历史（管理面只读视图，本进程视角）。
 *
 * <p>由 {@link ScatterMemberEventBridge} 在发布 Spring 事件时同步记录最近
 * {@value #CAPACITY} 条变更；面板首屏可直接读历史，不必等轮询差分。
 * 记录不持久化，重启后从空开始。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ScatterMemberEventHistory {

    /**
     * 历史条数上限。
     */
    private static final int CAPACITY = 200;

    /**
     * 历史队列（头为最新）。
     */
    private final ConcurrentLinkedDeque<ScatterMemberEvent> events = new ConcurrentLinkedDeque<>();

    /**
     * 记录一次变更。
     *
     * @param serviceName 服务分组（发现路径）
     * @param event       变更类型
     * @param discovery   变更后的成员条目
     */
    public void record(String serviceName, Event event, Discovery discovery) {
        if (discovery == null || event == null) {
            return;
        }
        ScatterMemberEvent entry = new ScatterMemberEvent(serviceName, event, snapshot(discovery), System.currentTimeMillis());
        events.addFirst(entry);
        while (events.size() > CAPACITY) {
            events.removeLast();
        }
    }

    /**
     * 读取历史（最新在前）。
     *
     * @param limit 最多返回条数（&le;0 返回全部）
     * @return 历史快照列表
     */
    public List<ScatterMemberEvent> list(int limit) {
        List<ScatterMemberEvent> out = new ArrayList<>();
        for (ScatterMemberEvent entry : events) {
            if (limit > 0 && out.size() >= limit) {
                break;
            }
            out.add(entry);
        }
        return out;
    }

    /**
     * 历史条数。
     *
     * @return 条数
     */
    public int size() {
        return events.size();
    }

    /**
     * 记录一次运行期管理操作（admin 事件，如 drain/strategy/weight/reset/sync）。
     *
     * <p>与成员事件同列入历史，类型用 {@code ADMIN} 并在 {@code metadata.detail}
     * 放操作摘要；供时间线区分「谁动了什么」。</p>
     *
     * @param action 操作名（如 {@code drain}）
     * @param detail 操作摘要（含操作人/前后值）
     */
    public void recordAdmin(String action, String detail) {
        Discovery marker = Discovery.builder()
                .id("admin:" + action)
                .serverId("admin:" + action)
                .protocol("admin")
                .metadata(java.util.Map.of("detail", detail == null ? "" : detail))
                .build();
        events.addFirst(new ScatterMemberEvent("admin", Event.UPDATE, marker, System.currentTimeMillis()));
        while (events.size() > CAPACITY) {
            events.removeLast();
        }
    }

    /**
     * 复制成员条目的关键字段，避免历史条目被后续原地更新污染。
     *
     * @param discovery 原条目
     * @return 快照条目
     */
    private Discovery snapshot(Discovery discovery) {
        return Discovery.builder()
                .id(discovery.getId())
                .serverId(discovery.getServerId())
                .scatterId(discovery.getScatterId())
                .protocol(discovery.getProtocol())
                .host(discovery.getHost())
                .port(discovery.getPort())
                .uriSpec(discovery.getUriSpec())
                .weight(discovery.getWeight())
                .metadata(discovery.getMetadata() == null
                        ? java.util.Collections.<String, String>emptyMap()
                        : new java.util.LinkedHashMap<>(discovery.getMetadata()))
                .env(discovery.getEnv())
                .build();
    }
}
