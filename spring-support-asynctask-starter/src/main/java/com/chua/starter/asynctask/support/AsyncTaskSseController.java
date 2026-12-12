package com.chua.starter.asynctask.support;

import com.chua.asynctask.TaskEngine;
import com.chua.asynctask.event.TaskEvent;
import com.chua.asynctask.event.TaskEventType;
import com.chua.asynctask.runtime.Task;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 异步任务 SSE 端点。
 *
 * <p>直接用 Spring 的 {@link SseEmitter}，不经过共享的 SSE 广播模板：任务流是
 * 「一连接一订阅」的，用广播模板要么退化成全量推给所有人再让前端过滤，要么按
 * clientId 反查会话，都不如一条连接一个退订干净。</p>
 *
 * <p>断线重连由客户端重建连接；进度帧只在内存，不补发历史，因为下一次进度或终态
 * 会校正视图。终态后服务端主动结束流，避免连接泄漏。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
@RestController
@RequestMapping("/v2/asynctask")
@ConditionalOnClass(SseEmitter.class)
@ConditionalOnProperty(prefix = AsyncTaskProperties.PRE, name = "push.sse", havingValue = "true", matchIfMissing = true)
public class AsyncTaskSseController {

    /**
     * 心跳间隔（毫秒）：代理与浏览器都会掐掉长时间无字节的流
     */
    private static final long PING_INTERVAL_MS = 15_000L;

    /**
     * 任务引擎
     */
    private final TaskEngine taskEngine;

    /**
     * 心跳线程
     */
    private final ScheduledExecutorService pinger = new java.util.concurrent.ScheduledThreadPoolExecutor(1, runnable -> {
        Thread thread = new Thread(runnable, "asynctask-sse-ping");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 构造。
     *
     * @param taskEngine 任务引擎
     */
    public AsyncTaskSseController(TaskEngine taskEngine) {
        this.taskEngine = taskEngine;
    }

    /**
     * 订阅任务事件。
     *
     * @param taskId 任务标识，为空订阅全部
     * @return SSE 流
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam(required = false) String taskId,
                             @RequestParam(required = false) String lastEventId) {
        SseEmitter emitter = new SseEmitter(0L);
        sendSnapshot(emitter, taskId);
        long after = parseSeq(lastEventId);
        Object replayLock = new Object();
        AtomicLong cursor = new AtomicLong(after);
        AtomicBoolean replaying = new AtomicBoolean(taskId != null);
        List<TaskEvent> pending = new ArrayList<>();
        var subscription = taskEngine.events()
                .filter(event -> taskId == null || taskId.equals(event.taskId()))
                .subscribe(event -> {
                    synchronized (replayLock) {
                        if (replaying.get()) {
                            pending.add(event);
                            return;
                        }
                        if (event.seq() <= cursor.get()) {
                            return;
                        }
                        cursor.set(event.seq());
                        push(emitter, event, taskId);
                    }
                },
                        error -> complete(emitter, error),
                        () -> complete(emitter, null));
        if (taskId != null) {
            synchronized (replayLock) {
                for (TaskEvent event : taskEngine.eventsSince(taskId, after)) {
                    if (event.seq() <= cursor.get()) {
                        continue;
                    }
                    cursor.set(event.seq());
                    push(emitter, event, taskId);
                }
                replaying.set(false);
                pending.sort(Comparator.comparingLong(TaskEvent::seq));
                for (TaskEvent event : pending) {
                    if (event.seq() <= cursor.get()) {
                        continue;
                    }
                    cursor.set(event.seq());
                    push(emitter, event, taskId);
                }
            }
        } else {
            replaying.set(false);
        }
        ScheduledFuture<?> heartbeat = pinger.scheduleAtFixedRate(() -> ping(emitter),
                PING_INTERVAL_MS, PING_INTERVAL_MS, TimeUnit.MILLISECONDS);
        emitter.onCompletion(() -> {
            subscription.dispose();
            heartbeat.cancel(false);
        });
        emitter.onTimeout(() -> {
            subscription.dispose();
            heartbeat.cancel(false);
        });
        emitter.onError(error -> {
            subscription.dispose();
            heartbeat.cancel(false);
        });
        return emitter;
    }

    /**
     * 解析续传游标。
     *
     * @param lastEventId 客户端带回的事件序号，可空
     * @return 序号，非法或空返回 -1（全量补发）
     */
    private static long parseSeq(String lastEventId) {
        if (lastEventId == null || lastEventId.isBlank()) {
            return -1L;
        }
        try {
            return Long.parseLong(lastEventId.trim());
        } catch (NumberFormatException error) {
            return -1L;
        }
    }

    /**
     * 首帧快照：让前端先拿到当前状态，不必等下一次进度。
     *
     * @param emitter SSE 流
     * @param taskId  任务标识，可空
     */
    private void sendSnapshot(SseEmitter emitter, String taskId) {
        try {
            if (taskId == null) {
                emitter.send(SseEmitter.event().name("snapshot")
                        .data(Map.of("stats", taskEngine.stats()), MediaType.APPLICATION_JSON));
                return;
            }
            Task task = taskEngine.find(taskId).orElse(null);
            if (task == null) {
                emitter.send(SseEmitter.event().name("error")
                        .data(Map.of("message", "任务不存在: " + taskId), MediaType.APPLICATION_JSON));
                return;
            }
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("taskId", task.taskId());
            snapshot.put("taskTraceId", task.taskTraceId());
            snapshot.put("parentTaskId", task.parentTaskId());
            snapshot.put("handler", task.spec().handlerName());
            snapshot.put("state", task.state().name());
            snapshot.put("attempt", task.attempt());
            snapshot.put("depth", task.depth());
            snapshot.put("createdAt", task.createdAt());
            snapshot.put("startAt", task.startAt());
            snapshot.put("finishAt", task.finishAt());
            snapshot.put("costMs", task.costMs());
            snapshot.put("error", task.error());
            snapshot.put("result", task.result());
            emitter.send(SseEmitter.event().name("snapshot").data(snapshot, MediaType.APPLICATION_JSON));
        } catch (Exception error) {
            log.debug("[asynctask] 快照推送失败 cause={}", error.getMessage());
        }
    }

    /**
     * 推送一帧事件。
     *
     * @param emitter SSE 流
     * @param event   任务事件
     * @param taskId  过滤用的任务标识
     */
    private void push(SseEmitter emitter, TaskEvent event, String taskId) {
        try {
            String name = switch (event.type()) {
                case START -> "start";
                case EXECUTE -> "execute";
                case PROGRESS -> "progress";
                case LOG -> "log";
                case COMPLETE -> "complete";
            };
            emitter.send(SseEmitter.event().id(String.valueOf(event.seq())).name(name)
                    .data(event, MediaType.APPLICATION_JSON));
            if (taskId != null && event.type() == TaskEventType.COMPLETE) {
                complete(emitter, null);
            }
        } catch (Exception error) {
            complete(emitter, error);
        }
    }

    /**
     * 心跳。
     *
     * @param emitter SSE 流
     */
    private void ping(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("ping").data("1"));
        } catch (Exception error) {
            complete(emitter, error);
        }
    }

    /**
     * 结束流（幂等）。
     *
     * @param emitter SSE 流
     * @param error   异常，可空
     */
    private void complete(SseEmitter emitter, Throwable error) {
        try {
            if (error != null) {
                emitter.completeWithError(error);
            } else {
                emitter.complete();
            }
        } catch (Throwable ignore) {
            // 客户端已断开时重复 complete 会抛，忽略
        }
    }
}
