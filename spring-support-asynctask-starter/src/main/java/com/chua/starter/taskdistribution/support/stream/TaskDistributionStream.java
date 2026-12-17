package com.chua.starter.taskdistribution.support.stream;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.taskdistribution.manager.TaskManager;
import com.chua.common.support.taskdistribution.manager.TaskStateListener;
import com.chua.common.support.taskdistribution.task.TaskResult;
import com.chua.common.support.taskdistribution.task.TaskStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 任务派发实时推送（SSE）。
 *
 * <p>任务状态变化时向已连接客户端推送 {@code task-changed}（载荷只带 taskId/status/at，
 * 页面据此静默重查列表，不推送全量快照，避免大列表放大带宽）。</p>
 *
 * <p>会话超时 0（不超时），断连自动摘除；每 20 秒发一次注释帧保活。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
public final class TaskDistributionStream implements AutoCloseable {

    /**
     * 已连接客户端
     */
    private final Set<SseEmitter> emitters = ConcurrentHashMap.newKeySet();

    /**
     * 保活线程
     */
    private final ScheduledExecutorService keepAlive;

    /**
     * 构造：注册任务状态监听，状态变化即推送。
     *
     * @param taskManager 任务管理器
     */
    public TaskDistributionStream(TaskManager taskManager) {
        TaskStateListener listener = new TaskStateListener() {
            @Override
            public void onStateChanged(String taskId, TaskStatus oldState, TaskStatus newState) {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("taskId", taskId);
                data.put("oldStatus", oldState == null ? null : oldState.name());
                data.put("status", newState == null ? null : newState.name());
                data.put("at", System.currentTimeMillis());
                broadcast("task-changed", data);
            }

            @Override
            public void onCompleted(TaskResult<?> result) {
                if (result == null || result.getTaskId() == null) {
                    return;
                }
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("taskId", result.getTaskId());
                data.put("status", result.isSuccess() ? TaskStatus.SUCCESS.name() : TaskStatus.FAILED.name());
                data.put("at", System.currentTimeMillis());
                broadcast("task-completed", data);
            }
        };
        taskManager.addStateListener(listener);
        keepAlive = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "task-distribution-sse-keepalive");
            thread.setDaemon(true);
            return thread;
        });
        keepAlive.scheduleAtFixedRate(this::ping, 20, 20, TimeUnit.SECONDS);
    }

    /**
     * 建立一条 SSE 连接：先推一帧 {@code connected} 触发首屏刷新，之后按状态变化推送。
     *
     * @return SseEmitter
     */
    public SseEmitter open() {
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(error -> emitters.remove(emitter));
        emitters.add(emitter);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("initial", true);
        data.put("at", System.currentTimeMillis());
        send(emitter, "task-changed", data);
        return emitter;
    }

    /**
     * 当前连接数。
     *
     * @return 连接数
     */
    public int size() {
        return emitters.size();
    }

    /**
     * 广播一条事件。
     *
     * @param event 事件名
     * @param data  载荷
     */
    private void broadcast(String event, Map<String, Object> data) {
        if (emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            send(emitter, event, data);
        }
    }

    /**
     * 发送一帧给单个客户端，失败即摘除。
     *
     * @param emitter 客户端
     * @param event   事件名
     * @param data    载荷
     */
    private void send(SseEmitter emitter, String event, Map<String, Object> data) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("module", "taskdistribution");
        frame.put("event", event);
        frame.put("data", data);
        frame.put("timestamp", System.currentTimeMillis());
        try {
            emitter.send(SseEmitter.event().name(event).data(Json.toJson(frame)));
        } catch (Exception error) {
            emitters.remove(emitter);
            try {
                emitter.completeWithError(error);
            } catch (Exception ignored) {
                // 客户端已断开，忽略
            }
        }
    }

    /**
     * 保活：发 SSE 注释帧（不会触发前端 message 事件）。
     */
    private void ping() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("keepalive"));
            } catch (Exception error) {
                emitters.remove(emitter);
                try {
                    emitter.completeWithError(error);
                } catch (Exception ignored) {
                    // 客户端已断开，忽略
                }
            }
        }
    }

    @Override
    public void close() {
        keepAlive.shutdownNow();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // 关闭阶段忽略
            }
        }
        emitters.clear();
    }
}
