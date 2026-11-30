package com.chua.starter.ai.support.controller;

import com.chua.common.support.ai.agent.AgentTrace;
import com.chua.starter.ai.support.configuration.client.GlobalSettingReader;
import com.chua.starter.ai.support.manage.service.PlatformAccessKeyService;
import com.chua.starter.ai.support.service.AiSessionEventBroadcaster;
import com.chua.starter.ai.support.service.ChatStopService;
import com.chua.starter.ai.support.stream.ChatFrameSink;
import com.chua.starter.ai.support.stream.ChatStreamOrchestrator;
import com.chua.starter.ai.support.stream.ChatStreamRegistry;
import com.chua.starter.ai.support.stream.IdleTimeoutChatFrameSink;
import com.chua.starter.ai.support.stream.PreparedChat;
import com.chua.starter.ai.support.stream.SseChatFrameSink;
import com.chua.starter.ai.support.util.AiUserContext;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.OutputStream;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Guada 前端聊天 SSE 控制器（薄传输适配层）。
 *
 * <p>聊天的解析、归属校验、落库与流式编排全部在 {@link ChatStreamOrchestrator}（SSE/WebSocket 共用）；
 * 本控制器只负责建立 SSE 响应、把帧写成裸 {@code data:} 字节。停止逻辑见 {@link ChatStreamRegistry}。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@RestController
@RequestMapping("/v2/chat")
@ApiReturnFormatIgnore
@RequiredArgsConstructor
@Slf4j
public class ChatStreamController {

    private final ChatStreamOrchestrator orchestrator;
    private final ChatStreamRegistry registry;

    /**
     * 停止业务：结束活跃轮次并关闭该会话的待审批单
     */
    private final ChatStopService chatStopService;

    private final ObjectMapper objectMapper;

    /**
     * 会话事件广播器（流开始/结束跨标签页同步）
     */
    private final AiSessionEventBroadcaster sessionEventBroadcaster;

    /**
     * 平台访问密钥校验（web:/onnx: 模型逐请求门禁）
     */
    private final PlatformAccessKeyService platformAccessKeyService;

    /**
     * 全局设置读取器（用户覆盖优先）：解析会话超时时间
     */
    private final GlobalSettingReader globalSettingReader;

    /**
     * 会话超时配置所在分组（设置中心 → 会话配置）
     */
    private static final String GROUP_SESSION = "session";

    /**
     * 会话超时配置字段名
     */
    private static final String FIELD_STREAM_IDLE_TIMEOUT = "stream_idle_timeout_minutes";

    /**
     * 会话超时兜底值（分钟）：配置缺失/非法时用这个
     */
    private static final int DEFAULT_IDLE_TIMEOUT_MINUTES = 5;

    /**
     * 会话超时可配置区间下限（分钟）
     */
    private static final int MIN_IDLE_TIMEOUT_MINUTES = 1;

    /**
     * 会话超时可配置区间上限（分钟）
     */
    private static final int MAX_IDLE_TIMEOUT_MINUTES = 180;

    /**
     * 给帧槽套上「会话超时」看门狗。
     *
     * <p>超时时长按<b>发起本轮的用户</b>解析（该用户的覆盖优先、全局兜底），
     * 因此每个用户可以有自己的超时时长。配置为 0 表示不限制，此时原样返回、不计时。</p>
     *
     * @param sink      真实帧槽，不允许为 null
     * @param sessionId 会话标识
     * @param userId    发起本轮的用户标识，可为空
     * @return 带看门狗的帧槽（已启动计时）
     */
    private ChatFrameSink withIdleTimeout(ChatFrameSink sink, String sessionId, String userId) {
        int minutes = resolveIdleTimeoutMinutes(userId);
        ChatFrameSink wrapped = IdleTimeoutChatFrameSink.wrap(sink, sessionId, minutes);
        if (wrapped instanceof IdleTimeoutChatFrameSink watchdog) {
            watchdog.start();
        }
        return wrapped;
    }

    /**
     * 给帧槽套上「会话事件广播」：流结束时向该用户的所有标签页发 stream_finished。
     *
     * <p>结束时机取 sendDone / close 中先到者（编排器所有收尾路径都会经过其中之一，
     * {@code finished} 原子标记保证每轮只广播一次）；结束原因取自最后的 finish 帧
     * （{@code stop} 映射为前端口径的 {@code completed}，其余原样透传）。
     * 发起方标签页（X-Client-Id）在请求线程捕获——异步收尾线程没有请求上下文，
     * 不预取就拿不到 source。</p>
     *
     * @param delegate  真实帧槽，不允许为 null
     * @param sessionId 会话标识，不允许为 null
     * @param userId    发起本轮的用户标识，可为空（空则广播器不推送）
     * @return 带事件广播的帧槽
     */
    private ChatFrameSink withSessionEvents(ChatFrameSink delegate, String sessionId, String userId) {
        String source = currentClientId();
        return new ChatFrameSink() {
            /**
             * 每轮只广播一次结束事件
             */
            private final AtomicBoolean finished = new AtomicBoolean(false);
            /**
             * 结束原因（默认按正常完成；以最后的 finish 帧为准）
             */
            private volatile String reason = "completed";

            @Override
            public void sendEvent(Map<String, Object> event) {
                if (event != null && "finish".equals(event.get("type"))) {
                    Object finishReason = event.get("finishReason");
                    if (finishReason == null) {
                        reason = "completed";
                    } else {
                        String value = String.valueOf(finishReason);
                        reason = "stop".equals(value) ? "completed" : value;
                    }
                }
                delegate.sendEvent(event);
            }

            @Override
            public void sendTrace(AgentTrace trace) {
                delegate.sendTrace(trace);
            }

            @Override
            public void sendDone() {
                publishFinishedOnce();
                delegate.sendDone();
            }

            @Override
            public boolean isCancelled() {
                return delegate.isCancelled();
            }

            @Override
            public void markCancelled() {
                delegate.markCancelled();
            }

            @Override
            public void close() {
                publishFinishedOnce();
                delegate.close();
            }

            /**
             * 首次到达的收尾点广播 stream_finished，其后忽略
             */
            private void publishFinishedOnce() {
                if (!finished.compareAndSet(false, true)) {
                    return;
                }
                try {
                    sessionEventBroadcaster.publish(AiSessionEventBroadcaster.TYPE_STREAM_FINISHED,
                            userId, sessionId, Map.of("reason", reason), source);
                } catch (Exception e) {
                    log.warn("[ChatStream] 广播 stream_finished 失败 sessionId={}: {}", sessionId, e.getMessage());
                }
            }
        };
    }

    /**
     * 从当前请求线程读前端标签页标识（X-Client-Id）。
     *
     * @return 标签页标识；无请求上下文或未携带时为 {@code null}
     */
    private String currentClientId() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest().getHeader("X-Client-Id");
        }
        return null;
    }

    /**
     * 解析该用户生效的会话超时时长（分钟）。
     *
     * @param userId 用户标识，可为空（此时只读全局层）
     * @return 超时分钟数；0 表示不限制
     */
    private int resolveIdleTimeoutMinutes(String userId) {
        String raw = globalSettingReader.getStrAs(userId, GROUP_SESSION, FIELD_STREAM_IDLE_TIMEOUT);
        if (raw == null || raw.isBlank()) {
            return DEFAULT_IDLE_TIMEOUT_MINUTES;
        }
        int minutes;
        try {
            minutes = Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("[ChatStream] {} 非整数，回落默认值: {}", FIELD_STREAM_IDLE_TIMEOUT, raw);
            return DEFAULT_IDLE_TIMEOUT_MINUTES;
        }
        if (minutes <= 0) {
            // 0 或负数 = 显式关闭超时：不计时，保持原有行为
            return 0;
        }
        return Math.min(Math.max(minutes, MIN_IDLE_TIMEOUT_MINUTES), MAX_IDLE_TIMEOUT_MINUTES);
    }

    /**
     * SSE 流式聊天。
     *
     * @param body     请求体，不允许为 null
     * @param response  响应，不允许为 null
     * @return SseEmitter 对象
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody Map<String, Object> body,
                             @RequestHeader(value = PlatformAccessKeyService.HEADER_ONNX_APP_KEY, required = false) String onnxKey,
                             @RequestHeader(value = PlatformAccessKeyService.HEADER_WEB_APP_KEY, required = false) String webKey,
                             HttpServletResponse response) {
        synchronized (registry.lockFor(body.get("sessionId"))) {
        // 0. 平台密钥门禁：web:/onnx: 前缀模型必须携带匹配密钥（管理员豁免、未配置放行）
        assertPlatformModelAllowed(body, onnxKey, webKey);
        // 1. 同步准备：归属/权限错误在此抛出，返回标准 JSON（尚未声明 event-stream）
        PreparedChat p = orchestrator.prepare(body);

        // 0L = 不超时
        SseEmitter emitter = new SseEmitter(0L);
        OutputStream os;
        try {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control", "no-cache");
            response.setHeader("X-Accel-Buffering", "no");
            os = response.getOutputStream();
        } catch (Exception e) {
            throw new IllegalStateException("无法建立 SSE 输出流", e);
        }

        // 2. 帧槽：写裸 data 字节；结束时完成 emitter
        SseChatFrameSink sink = new SseChatFrameSink(objectMapper, os, () -> {
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("[ai] 操作失败，已忽略: {}", e.getMessage());
            }
        });
        // 2.5 帧槽套上「会话超时」看门狗后再注册：
        // registry 存的是带看门狗的槽，「停止生成」与超时收口才会作用在同一层，
        // 否则取消会绕过看门狗、直接关掉真实传输，留下一个还在跑的看门狗。
        ChatFrameSink guarded = withIdleTimeout(sink, p.sessionId(), p.memoryUser());
        // 2.6 再套上「会话事件广播」：流结束（sendDone/close）时向该用户广播 stream_finished
        ChatFrameSink eventAware = withSessionEvents(guarded, p.sessionId(), p.memoryUser());
        registry.register(p.sessionId(), p.memoryUser(), eventAware);
        registerCleanup(emitter, p.sessionId(), eventAware);

        // 广播流开始：其他标签页把该会话标为「工作中」（发起方标签页按 source 区分）
        sessionEventBroadcaster.publish(AiSessionEventBroadcaster.TYPE_STREAM_STARTED,
                p.memoryUser(), p.sessionId(), null);

        // 3. 异步产出帧
        orchestrator.execute(p, eventAware);
        return emitter;
        }
    }

    /**
     * 人工确认（human-in-the-loop）恢复：前端对计划批准/拒绝后调用，
     * 携带 replyId 与各工具决策，Agent 从暂停处继续。
     *
     * @param body     请求体（sessionId/replyId/modelId/characterId/decisions）
     * @param response HTTP 响应
     * @return SSE 发射器
     */
    @PostMapping(value = "/resume", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter resume(@RequestBody(required = false) Map<String, Object> body,
                             @RequestHeader(value = PlatformAccessKeyService.HEADER_ONNX_APP_KEY, required = false) String onnxKey,
                             @RequestHeader(value = PlatformAccessKeyService.HEADER_WEB_APP_KEY, required = false) String webKey,
                             HttpServletResponse response) {
        Map<String, Object> safeBody = body != null ? body : new java.util.LinkedHashMap<>();
        synchronized (registry.lockFor(safeBody.get("sessionId"))) {
        // 平台密钥门禁：恢复轮次同样按模型前缀校验
        assertPlatformModelAllowed(safeBody, onnxKey, webKey);
        PreparedChat p = orchestrator.prepareResume(safeBody);

        SseEmitter emitter = new SseEmitter(0L);
        OutputStream os;
        try {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control", "no-cache");
            response.setHeader("X-Accel-Buffering", "no");
            os = response.getOutputStream();
        } catch (Exception e) {
            throw new IllegalStateException("无法建立 SSE 输出流", e);
        }

        SseChatFrameSink sink = new SseChatFrameSink(objectMapper, os, () -> {
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("[ai] 操作失败，已忽略: {}", e.getMessage());
            }
        });

        // 恢复轮次同样套会话超时看门狗（注册的是带看门狗的槽，取消/停止才会作用在真实传输上）
        ChatFrameSink guardedResume = withIdleTimeout(sink, p.sessionId(), p.memoryUser());
        // 再套上「会话事件广播」：流结束时广播 stream_finished
        ChatFrameSink eventAwareResume = withSessionEvents(guardedResume, p.sessionId(), p.memoryUser());
        // 只注册最终包装槽一次（此前裸槽与看门狗槽各注册一次，先注册的裸槽会让停止绕过看门狗）
        registry.register(p.sessionId(), p.memoryUser(), eventAwareResume);
        registerCleanup(emitter, p.sessionId(), eventAwareResume);

        // 广播流开始：恢复轮次同样是活跃流
        sessionEventBroadcaster.publish(AiSessionEventBroadcaster.TYPE_STREAM_STARTED,
                p.memoryUser(), p.sessionId(), null);

        orchestrator.executeResume(p, eventAwareResume);
        return emitter;
        }
    }

    /**
     * 停止指定会话的流式输出，并关闭等待中的审批单。
     *
     * @param sessionId 会话ID，不允许为 null
     * @return 结果（含本次关闭的审批单数）
     */
    @PostMapping("/stream/{sessionId}/stop")
    public Map<String, Object> stop(@PathVariable String sessionId) {
        int cancelledApprovals = chatStopService.stop(sessionId, AiUserContext.currentUserId());
        return Map.of("success", true, "cancelledApprovals", cancelledApprovals);
    }

    /**
     * 平台密钥门禁：请求体里的模型（modelId / model，复合 id 形态 {@code <providerId>:<model>}）
     * 前缀为 web / onnx 时，非管理员必须携带匹配的平台密钥请求头。
     *
     * @param body    请求体，可为 null
     * @param onnxKey ONNX 平台密钥请求头值，可为 null
     * @param webKey  Web 平台密钥请求头值，可为 null
     */
    private void assertPlatformModelAllowed(Map<String, Object> body, String onnxKey, String webKey) {
        Object modelId = body != null ? body.get("modelId") : null;
        if (modelId == null || String.valueOf(modelId).isBlank()) {
            modelId = body != null ? body.get("model") : null;
        }
        platformAccessKeyService.assertChatModelAllowed(
                modelId == null ? null : String.valueOf(modelId), onnxKey, webKey);
    }

    /**
     * 注册连接清理：完成/超时/错误时从注册表移除。
     *
     * @param emitter   发射器
     * @param sessionId 会话标识
     * @param sink 本轮输出槽
     */
    private void registerCleanup(SseEmitter emitter, String sessionId, ChatFrameSink sink) {
        emitter.onCompletion(() -> registry.remove(sessionId, sink));
        emitter.onTimeout(() -> {
            registry.remove(sessionId, sink);
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("[ai] 操作失败，已忽略: {}", e.getMessage());
            }
        });
        emitter.onError(t -> registry.remove(sessionId, sink));
    }
}
