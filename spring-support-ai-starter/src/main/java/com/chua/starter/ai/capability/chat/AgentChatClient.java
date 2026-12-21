package com.chua.starter.ai.capability.chat;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentResponse;
import com.chua.common.support.ai.agent.AgentStreamEvent;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatCall;
import com.chua.common.support.ai.chat.ChatResponse;
import com.chua.common.support.ai.chat.ChatSyncResponse;
import com.chua.common.support.ai.chat.ModelDefinition;
import com.chua.common.support.proxy.ProxyProvider;
import com.chua.common.support.reflection.ReflectUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicBoolean;
import com.chua.common.support.utils.StringUtils;

/**
 * Agent 对话客户端 —— 将 Agent 运行时包装为 对话客户端。
 *
 * <p>用于将已注册的 Agent 实例暴露为可被对话链路调用的 ChatClient，
 * 注册到 {@link com.chua.starter.ai.capability.registry.ChatClientRegistry} 后
 * 即可在模型管理页中选择使用。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
public class AgentChatClient implements ChatClient {

    /**
     * 默认模型名称
     */
    private static final String DEFAULT_MODEL = "agent-router";

    /**
     * 内部 Agent 实例
     */
    private final Agent agent;

    /**
     * 模型名称
     */
    private String model = DEFAULT_MODEL;

    /**
     * 关闭钩子：释放 Agent 运行时私有的资源（如 MCP 连接），由构建方注入
     */
    private Runnable closeHook;

    /** 仅短生命周期包装器拥有 Agent；注册表持有的实例由注册表关闭。 */
    private boolean closeAgent;

    /** 防止流结束与调用方收尾路径重复释放同一组私有资源。 */
    private final AtomicBoolean closed = new AtomicBoolean();

    /**
     * 工具观察者：TOOL_START 时旁路回调 {@code (toolName, toolInput)}，可空。
     * 由构建方注入（如会话待办镜像），只旁路消费、不影响对话主链路。
     */
    private transient BiConsumer<String, String> toolObserver;

    /**
     * 当前正在跑的流订阅；{@link #interrupt()} 用它立刻掐断本客户端的执行。
     */
    private final java.util.concurrent.atomic.AtomicReference<StreamExecution> currentStream =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * 创建 Agent对话客户端 实例
     *
     * @param agent Agent 运行时实例
     */
    public AgentChatClient(Agent agent) {
        this.agent = agent;
    }

    /**
     * 注入关闭钩子并返回自身（链式）。
     *
     * @param hook 关闭动作，用于释放 MCP 等私有资源，可空
     * @return 当前客户端
     */
    public AgentChatClient withCloseHook(Runnable hook) {
        Runnable previous = this.closeHook;
        this.closeHook = previous == null ? hook : () -> {
            try {
                previous.run();
            } finally {
                if (hook != null) {
                    hook.run();
                }
            }
        };
        return this;
    }

    /**
     * 将 Agent 的模型客户端设为借用视图，Agent 关闭时不关闭被共享的底层客户端。
     * @param client 被借用的模型客户端
     * @return 不拥有底层客户端的代理
     */
    public static ChatClient borrowedClient(ChatClient client) {
        return ProxyProvider.of(ChatClient.class).target(client).tryAsm(false).tryJavassist(false)
                .enableAnnotationScan(false).enableArround(false)
                .methodIntercept((target, method, args, proxy) -> {
                    if ("close".equals(method.getName()) && method.getParameterCount() == 0) {
                        return null;
                    }
                    Object result = ReflectUtils.invokeProxy(client, method, args);
                    return result == client ? proxy : result;
                }).build();
    }

    /**
     * 取得短生命周期 Agent 的关闭权，始终先关闭 Agent，再执行私有资源钩子。
     * 调用方需先保护其借用的 ChatClient；重复调用不重复登记关闭动作。
     * @return 当前客户端
     */
    public AgentChatClient withAgentClose() {
        closeAgent = true;
        return this;
    }

    /**
     * 注入工具观察者并返回自身（链式）。
     *
     * @param observer TOOL_START 时回调 {@code (toolName, toolInput)}，可空
     * @return 当前客户端
     */
    public AgentChatClient withToolObserver(BiConsumer<String, String> observer) {
        this.toolObserver = observer;
        return this;
    }

    /**
     * 旁路通知工具观察者（仅 TOOL_START 时调用）。
     *
     * <p>观察者异常只记日志、不外抛，保证工具事件不影响对话流。</p>
     *
     * @param event 工具开始事件
     */
    private void notifyToolObserver(AgentStreamEvent event) {
        BiConsumer<String, String> observer = this.toolObserver;
        if (observer == null || event.getToolName() == null) {
            return;
        }
        try {
            observer.accept(event.getToolName(), event.getToolInput());
        } catch (Exception e) {
            log.warn("[AgentChatClient] 工具观察者回调失败 tool={}: {}", event.getToolName(), e.getMessage());
        }
    }

    /**
     * 获取内部 Agent 实例
     * @return 获取Agent的结果
     */
    public Agent getAgent() {
        return agent;
    }

    @Override
    public ChatClient model(String model) {
        this.model = model != null ? model : DEFAULT_MODEL;
        return this;
    }

    @Override
    public String chatSync(String prompt) {
        try {
            AgentResponse response = agent.run(prompt);
            requireSuccessfulResponse(response);
            return response.getOutput();
        } catch (Exception e) {
            log.error("[AgentChatClient] 调用 Agent 失败: {}", e.getMessage(), e);
            throw new IllegalStateException("Agent 调用失败", e);
        }
    }

    @Override
    public ChatSyncResponse chatSyncWithResponse(String prompt) {
        try {
            AgentResponse response = agent.run(prompt);
            requireSuccessfulResponse(response);
            return ChatSyncResponse.builder()
                    .text(response.getOutput())
                    .usage(response.getUsage())
                    .build();
        } catch (Exception e) {
            log.error("[AgentChatClient] 同步调用 Agent 失败: {}", e.getMessage(), e);
            throw new IllegalStateException("Agent 调用失败", e);
        }
    }

    /**
     * 底层以 metadata 表达的失败同样是调用失败，不能当作空答案继续编排。
     * @param response 运行结果
     */
    private static void requireSuccessfulResponse(AgentResponse response) {
        if (response == null) {
            throw new IllegalStateException("Agent 未返回执行结果");
        }
        var metadata = response.getMetadata();
        if (metadata == null) {
            return;
        }
        Object error = metadata.get("error");
        if (error != null && !String.valueOf(error).isBlank()) {
            throw new IllegalStateException(String.valueOf(error));
        }
        if (Boolean.TRUE.equals(metadata.get("aborted")) || Boolean.TRUE.equals(metadata.get("cancelled"))) {
            throw new java.util.concurrent.CancellationException("Agent 执行未完成");
        }
    }

    /**
     * 将编排调用的取消信号连到真实 Agent，包含取消早于订阅登记的情况。
     * @param prompt 输入
     * @param consumer 流式响应
     * @param onComplete 完成回调
     * @param onError 失败回调
     * @param call 本次调用生命周期
     */
    @Override
    public void chat(String prompt, Consumer<ChatResponse> consumer, Runnable onComplete,
                     Consumer<Throwable> onError, ChatCall call) {
        new StreamExecution(consumer, onComplete, onError, call).start(() -> agent.runStream(prompt));
    }

    @Override
    public void chat(String prompt, Consumer<ChatResponse> consumer) {
        chat(prompt, consumer, () -> {}, e -> log.error("[AgentChatClient] chat error: {}", e.getMessage(), e));
    }

    @Override
    public void chat(String prompt, Consumer<ChatResponse> consumer, Runnable onComplete, Consumer<Throwable> onError) {
        chat(prompt, consumer, onComplete, onError, null);
    }

    /**
     * 恢复执行：回传人工确认（human-in-the-loop）决策，订阅 Agent 恢复后的事件流。
     *
     * @param replyId    待确认请求回复 ID
     * @param decisions  各待确认工具的决策
     * @param consumer   流式响应回调
     * @param onComplete 完成回调
     * @param onError    异常回调
     */
    public void resume(String replyId,
                       List<com.chua.common.support.ai.agent.ConfirmationDecision> decisions,
                       Consumer<ChatResponse> consumer, Runnable onComplete,
                       Consumer<Throwable> onError) {
        resume(replyId, decisions, null, consumer, onComplete, onError);
    }

    /**
     * 恢复执行（携带用户修改意见）。
     *
     * @param replyId    待确认请求回复 ID
     * @param decisions  各待确认工具的决策
     * @param feedback   用户修改意见（规划模式「需要修改」），可空
     * @param consumer   流式响应回调
     * @param onComplete 完成回调
     * @param onError    异常回调
     */
    public void resume(String replyId,
                       List<com.chua.common.support.ai.agent.ConfirmationDecision> decisions,
                       String feedback,
                       Consumer<ChatResponse> consumer, Runnable onComplete,
                        Consumer<Throwable> onError) {
        new StreamExecution(consumer, onComplete, onError, null)
                .start(() -> agent.resumeStream(replyId, decisions, feedback));
    }

    /**
     * 一次流调用独占的生命周期；普通调用和审批恢复共用事件转发与终止处理。
     */
    private final class StreamExecution {
        /** 正文、轨迹与状态的接收方。 */
        private final Consumer<ChatResponse> consumer;
        /** 成功结束回调。 */
        private final Runnable onComplete;
        /** 失败结束回调。 */
        private final Consumer<Throwable> onError;
        /** 可选的外部调用生命周期。 */
        private final ChatCall call;
        /** 订阅之前就可取消，避免取消先于真实订阅登记而泄漏。 */
        private final reactor.core.Disposable.Swap subscription = reactor.core.Disposables.swap();
        /** 保证取消、成功和失败只能完成一次。 */
        private final AtomicBoolean finished = new AtomicBoolean();
        /** 用于 STOP 的完整正文。 */
        private final StringBuilder output = new StringBuilder();
        /** 最后一次实际完成事件的用量。 */
        private com.chua.common.support.ai.AiUsage usage;
        /** 仅有底层完成事件或待审批事件才可正常结束。 */
        private boolean completed;
        /** 审批请求是可恢复的正常暂停。 */
        private boolean awaitingConfirmation;

        /**
         * 创建尚未启动的调用。
         * @param consumer 响应接收方
         * @param onComplete 完成动作
         * @param onError 失败动作
         * @param call 外部取消契约，可为 null
         */
        private StreamExecution(Consumer<ChatResponse> consumer, Runnable onComplete,
                                Consumer<Throwable> onError, ChatCall call) {
            this.consumer = java.util.Objects.requireNonNull(consumer, "consumer");
            this.onComplete = java.util.Objects.requireNonNull(onComplete, "onComplete");
            this.onError = java.util.Objects.requireNonNull(onError, "onError");
            this.call = call;
        }

        /**
         * 登记取消后再创建并订阅底层流，同一客户端不允许并发运行。
         * @param source 延迟创建的实际 Agent 流
         */
        private void start(java.util.function.Supplier<reactor.core.publisher.Flux<AgentStreamEvent>> source) {
            if (call != null && call.isFinished()) {
                return;
            }
            if (!currentStream.compareAndSet(null, this)) {
                fail(new IllegalStateException("同一 Agent 客户端已有执行中的调用"));
                return;
            }
            if (call != null) {
                call.onCancel(this::cancel);
            }
            if (finished.get()) {
                return;
            }
            try {
                if (closed.get()) {
                    throw new IllegalStateException("Agent 客户端已关闭");
                }
                consumer.accept(ChatResponse.builder().state(ChatResponse.State.START).build());
                if (finished.get()) {
                    return;
                }
                reactor.core.publisher.BaseSubscriber<AgentStreamEvent> subscriber =
                        new reactor.core.publisher.BaseSubscriber<>() {
                            @Override
                            protected void hookOnNext(AgentStreamEvent event) { forward(event); }
                            @Override
                            protected void hookOnError(Throwable failure) { fail(failure); }
                            @Override
                            protected void hookOnComplete() { complete(); }
                        };
                subscription.update(subscriber);
                if (!finished.get()) {
                    var events = java.util.Objects.requireNonNull(source.get(), "Agent stream");
                    if (!finished.get()) {
                        events.subscribe(subscriber);
                    }
                }
            } catch (RuntimeException failure) {
                fail(failure);
            }
        }

        /**
         * 保留实时增量；未支持的结构化问题明确失败，不能作为成功空答案继续编排。
         * @param event Agent 事件
         */
        private void forward(AgentStreamEvent event) {
            if (finished.get() || event == null || event.getType() == null) {
                return;
            }
            try {
                switch (event.getType()) {
                    case REASONING_DELTA -> {
                        if (StringUtils.isNotEmpty(event.getDelta())) {
                            output.append(event.getDelta());
                            consumer.accept(ChatResponse.builder().state(ChatResponse.State.STREAMING)
                                    .content(event.getDelta()).build());
                        }
                    }
                    case THINKING_DELTA -> {
                        if (StringUtils.isNotEmpty(event.getDelta())) {
                            consumer.accept(ChatResponse.builder().state(ChatResponse.State.STREAMING)
                                    .reasoningContent(event.getDelta()).build());
                        }
                    }
                    case TRACE -> {
                        if (event.getTrace() != null) {
                            consumer.accept(ChatResponse.builder().state(ChatResponse.State.STREAMING)
                                    .trace(event.getTrace()).build());
                        }
                    }
                    case CONFIRMATION_REQUEST -> {
                        awaitingConfirmation = true;
                        consumer.accept(ChatResponse.builder().state(ChatResponse.State.STREAMING)
                                .confirmationRequest(com.chua.common.support.ai.agent.ConfirmationRequest.builder()
                                        .replyId(event.getReplyId()).items(event.getConfirmations()).build()).build());
                    }
                    case QUESTION_REQUEST -> fail(new IllegalStateException(
                            "Agent 等待结构化问题回复，当前对话客户端尚不支持该恢复契约"));
                    case TOOL_START -> notifyToolObserver(event);
                    case COMPLETE -> {
                        completed = true;
                        usage = event.getUsage();
                    }
                    case ERROR -> fail(new IllegalStateException(
                            StringUtils.isBlank(event.getToolOutput()) ? "Agent 执行错误" : event.getToolOutput()));
                    default -> { }
                }
            } catch (RuntimeException failure) {
                fail(failure);
            }
        }

        /** 只有真实完成或审批暂停才发送 STOP，缺失完成事件属于协议失败。 */
        private void complete() {
            if (!completed && !awaitingConfirmation) {
                fail(new IllegalStateException("Agent 流结束但未返回完成事件"));
                return;
            }
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            currentStream.compareAndSet(this, null);
            try {
                consumer.accept(ChatResponse.builder().state(ChatResponse.State.STOP)
                        .fullContent(output.toString()).usage(usage).build());
                onComplete.run();
            } catch (RuntimeException failure) {
                reportFailure(failure);
            } finally {
                subscription.dispose();
                if (call != null) {
                    call.close();
                }
            }
        }

        /**
         * 失败只上报一次，并在回调前关闭本次流；不影响同客户端的新调用。
         * @param failure 原始失败
         */
        private void fail(Throwable failure) {
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            stopTransport();
            reportFailure(failure);
        }

        /**
         * 即使响应接收方抛错，失败回调及资源完成动作仍必须执行。
         * @param failure 原始失败
         */
        private void reportFailure(Throwable failure) {
            try {
                consumer.accept(ChatResponse.builder().state(ChatResponse.State.ERROR)
                        .errorMessage(failure.getMessage()).build());
            } catch (RuntimeException callbackFailure) {
                if (callbackFailure != failure) {
                    failure.addSuppressed(callbackFailure);
                }
            }
            try {
                onError.accept(failure);
            } catch (RuntimeException callbackFailure) {
                if (callbackFailure != failure) {
                    failure.addSuppressed(callbackFailure);
                }
                log.warn("[AgentChatClient] 失败回调异常: {}", callbackFailure.getClass().getSimpleName());
            } finally {
                if (call != null) {
                    call.fail(failure);
                }
            }
        }

        /** 取消调用只停止当前执行，不伪造成功回调。 */
        private void cancel() {
            if (finished.compareAndSet(false, true)) {
                stopTransport();
            }
        }

        /** 只让仍持有当前执行槽的调用中断 Agent，旧回调不能中断下一轮。 */
        private void stopTransport() {
            subscription.dispose();
            if (currentStream.get() != this) {
                return;
            }
            try {
                agent.interrupt();
            } catch (RuntimeException failure) {
                log.warn("[AgentChatClient] 中断 Agent 失败: {}", failure.getClass().getSimpleName());
            } finally {
                currentStream.compareAndSet(this, null);
            }
        }
    }

    @Override
    public List<ModelDefinition> models() {
        String agentName = agent.getDefinition() != null ? agent.getDefinition().getName() : "unknown";
        return List.of(ModelDefinition.builder()
                .id(model)
                .name("Agent: " + agentName)
                .provider("agent")
                .description("Agent 运行时模型，通过路由自动委派给合适的子 Agent")
                .capabilities(List.of("chat", "tools", "skills", "routing"))
                .build());
    }

    /**
     * 中断当前执行：这是「停止」按钮真正能停住的那一层。
     *
     * <p>只关闭帧槽（SSE/WS）不会让正在跑的 Agent 停下来——opencode 实现是一个
     * 子进程，帧槽关了它照样在后台调模型、写日志、占端口。这里做两件事：</p>
     * <ol>
     *   <li>{@link Agent#interrupt()}：把中断信号交给 Agent 实现——
     *       opencode 强杀子进程、agentscope 关闭当前 Harness、langchain4j 跳出 ReAct 循环</li>
     *   <li>取消本客户端持有的订阅：立刻停止向上层继续推送事件</li>
     * </ol>
     */
    public void interrupt() {
        StreamExecution execution = currentStream.get();
        if (execution != null) {
            if (execution.call != null && !execution.call.isFinished()) {
                execution.call.cancel();
            }
            else {
                execution.cancel();
            }
            return;
        }
        Agent target = this.agent;
        if (target != null) {
            try {
                target.interrupt();
            } catch (Exception e) {
                log.warn("[AgentChatClient] 中断 Agent 失败: {}", e.getMessage());
            }
        }
    }

    @Override
    public void cancel() { interrupt(); }

    @Override
    public void close() {
        // 注册表实例默认仅释放钩子；临时实例显式取得关闭权后，先关闭 Agent，
        // 再释放 MCP 等私有资源。借用客户端代理负责保护底层共享模型客户端。
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        StreamExecution execution = currentStream.get();
        if (execution != null) {
            interrupt();
        }
        try {
            if (closeAgent) {
                agent.close();
            }
        } catch (Exception | Error e) {
            log.warn("[AgentChatClient] 关闭 Agent 失败", e);
        } finally {
            if (closeHook != null) {
                try {
                    closeHook.run();
                } catch (Exception | Error e) {
                    log.warn("[AgentChatClient] 执行关闭钩子失败", e);
                }
            }
        }
    }
}
