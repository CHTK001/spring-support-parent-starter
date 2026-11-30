package com.chua.starter.ai.support.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chua.common.support.ai.AiUsage;
import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentApprovalGate;
import com.chua.common.support.ai.agent.AgentBudget;
import com.chua.common.support.ai.agent.AgentDefinition;
import com.chua.common.support.ai.agent.AgentDecisionConfig;
import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.DecisionsClient;
import com.chua.common.support.ai.chat.ChatMessage;
import com.chua.common.support.ai.chat.ChatResponse;
import com.chua.common.support.ai.chat.ChatSyncResponse;
import com.chua.common.support.ai.chat.ChatToolCallData;
import com.chua.common.support.ai.chat.ModelDefinition;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.ai.chat.aggregate.AggregateChatClient;
import com.chua.starter.ai.support.chat.ChatSkillSupport;
import com.chua.starter.ai.support.configuration.agent.AgentRuntimeProfile;
import com.chua.starter.ai.support.configuration.agent.AgentExecutionSettings;
import com.chua.starter.ai.support.configuration.agent.AgentExecutionConfigurer;
import com.chua.starter.ai.support.configuration.runtime.AgentProviderFactory;
import com.chua.starter.ai.support.chat.AgentChatClient;
import com.chua.starter.ai.support.controller.AiSessionController;
import com.chua.starter.ai.support.npm.NpmMiddlewareChatClient;
import com.chua.starter.ai.support.npm.NpmPluginHostService;
import com.chua.starter.ai.support.npm.NpmPluginProperties;
import com.chua.starter.ai.support.entity.SysAiGroup;
import com.chua.starter.ai.support.entity.SysAiRole;
import com.chua.starter.ai.support.entity.SysAiServiceAccessLog;
import com.chua.starter.ai.support.entity.settings.SysAiModel;
import com.chua.starter.account.channel.service.AccountChannelModelService;
import com.chua.starter.account.channel.service.AccountChannelService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.common.support.log.MdcWrap;
import com.chua.starter.ai.support.manage.api.AgentMcpRuntimeService;
import com.chua.starter.ai.support.mapper.SysAiGroupMapper;
import com.chua.starter.ai.support.mapper.SysAiServiceAccessLogMapper;
import com.chua.starter.ai.support.mapper.settings.AiModelMapper;
import com.chua.starter.ai.support.mapper.SysAiGroupModelMapper;
import com.chua.starter.ai.support.mapper.SysAiRoleMapper;
import com.chua.starter.ai.support.interceptor.UsageRecorderInterceptor;
import com.chua.starter.ai.support.model.AiChatRequest;
import com.chua.starter.ai.support.model.AiChatResult;
import com.chua.starter.ai.support.model.AiClientProbe;
import com.chua.starter.ai.support.registry.ChatClientRegistry;
import com.chua.starter.ai.support.registry.AgentRegistry;
import com.chua.deeplearning.support.agent.opencode.OpencodeServerAgent;
import com.chua.starter.ai.support.service.AgentEvalRecorderProvider;
import com.chua.starter.ai.support.service.AiChatFacadeService;
import com.chua.starter.ai.support.service.AiSessionTodoService;
import com.chua.starter.ai.support.service.SessionGoalService;
import com.chua.starter.ai.support.service.SysAiGlobalSettingService;
import com.chua.starter.ai.support.service.SysAiAgentService;
import com.chua.starter.ai.support.manage.store.SysAiAgent;
import com.chua.starter.ai.support.service.SysAiGroupRoleResolver;
import com.chua.starter.ai.support.service.SysAiAppKeyService;
import com.chua.starter.ai.support.service.SysAiPricingService;
import com.chua.starter.ai.support.util.AiChatErrorMessages;
import com.chua.starter.ai.support.util.AiUserContext;
import com.chua.starter.ai.support.workspace.SessionWorkspaceResolver;
import com.chua.starter.ai.support.workspace.WorkspacePathResolver;
import com.chua.starter.ai.support.util.ProviderCredentials;
import com.chua.common.support.ai.chat.route.RouteTarget;
import com.chua.starter.ai.support.chat.ModelClientResolver;
import com.chua.starter.ai.support.chat.ProviderThrottle;
import com.chua.starter.ai.support.stream.ChatStreamRegistry;
import com.chua.starter.ai.support.util.ProviderRouteTargets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.StringUtils;

/**
 * AI 对话门面服务实现。
 *
 * <p>通过 {@link ChatClientRegistry} 路由到对应的 {@link ChatClient}，
 * 完成同步/流式对话、模型列表查询与模型定义查询。</p>
 *
 * <p>当请求指定的模型/提供商在模型管理（DB provider）中配置时，优先按 DB
 * 中的平台/地址/凭证/代理动态构建 对话客户端，使每个提供商可独立配置代理
 * （如 Google 需要单独走代理）。DB 未命中时回退全局注册中心。</p>
 *
 * <p>对话统一走底层 {@link com.chua.common.support.ai.chat.ChatClient} 的
 * {@code chatSyncWithResponse} / {@code chat} API，保证任意 SPI 客户端可被调用。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatFacadeServiceImpl implements AiChatFacadeService {

    private static final long SSE_TIMEOUT_MILLIS = 60_000L; // sse超时millis

    private final ChatClientRegistry chatClientRegistry; // 对话客户端registry
    private final SysAiGroupMapper sysAiGroupMapper; // sysAI群体映射器
    private final SysAiGroupModelMapper sysAiGroupModelMapper; // sysAI群体模型映射器
    private final SysAiPricingService sysAiPricingService; // sysaipricing服务
    private final AccountChannelService channelService; // 渠道业务（账号模块）
    private final AccountChannelModelService channelModelService;
    private final UsageRecorderInterceptor usageRecorderInterceptor; // usagerecorder拦截器
    private final AiModelMapper aiModelMapper; // 模型定义映射器（加载别名→主模型映射）
    private final ChatSkillSupport chatSkillSupport; // 已安装技能注入
    private final AgentMcpRuntimeService agentMcpRuntimeService; // 管理员 Agent 运行时 MCP 构建
    private final AgentApprovalGate agentApprovalGate; // Agent 工具风险裁决门（切片四审批闭环）
    private final SysAiGlobalSettingService globalSettingService; // 全局设置（工作目录基路径等）
    private final SessionWorkspaceResolver sessionWorkspaceResolver; // 会话绑定的项目目录（settings.workspacePath）
    private final WorkspacePathResolver workspacePathResolver; // 账号工作目录唯一口径（空配置兜底 ~/ai-workspace）
    private final ModelClientResolver modelClientResolver; // 渠道路由解析器（多账号 429 failover）
    private final AgentProviderFactory agentProviderFactory;
    private final AgentRegistry agentRegistry; // 仅解析定义；会话不复用注册表中的可变实例
    private final ChatStreamRegistry chatStreamRegistry; // 活跃流注册表：停止会话时中断在执行的那一轮
    private final SysAiAppKeyService sysAiAppKeyService; // appKey 台账：Token 总量配额的唯一累计写入口
    private final SysAiServiceAccessLogMapper accessLogMapper; // 访问日志：路由拓扑页「入站流量」的唯一写入口
    private final SysAiGroupRoleResolver sysAiGroupRoleResolver; // 分组默认角色（分组 → 角色 → 分形态提示词）
    private final SysAiRoleMapper sysAiRoleMapper; // 角色表：把子代理白名单（settings.agents）解析成可路由子 Agent
    private final AgentExecutionConfigurer executionConfigurer; // 所有 Agent 共用决策与执行配置
    private final SysAiAgentService managedAgentService; // 只读取托管配置，不借用可变运行时
    private final AiSessionTodoService sessionTodoService; // 会话待办镜像（opencode todowrite → sys_ai_session_todo）
    private final SessionGoalService sessionGoalService; // 会话目标（settings.goal.tokenBudget = 会话令牌预算）
    private final AgentEvalRecorderProvider agentEvalRecorderProvider; // Agent 评测记录器（懒加载单例）
    private final NpmPluginHostService npmPluginHostService; // npm 插件 Node 侧车宿主
    private final NpmPluginProperties npmPluginProperties; // npm 插件配置

    /**
     * DB 提供者 多 appKey 聚合客户端缓存（提供者标识::模型 → 客户端，5 分钟 TTL）。
     * 避免每次对话都重建多客户端聚合实例；凭证变更后最多延迟 5 分钟生效。
     */
    private static final long DB_CLIENT_CACHE_TTL_MILLIS = 5 * 60 * 1000L;
    /**
     * 别名映射缓存 TTL（5 分钟）：别名 → 主模型 code，从 sys_ai_model.sys_ai_model_aliases 加载。
     */
    private static final long ALIAS_CACHE_TTL_MILLIS = 5 * 60 * 1000L;
    /**
     * 别名映射缓存，**按账号分桶**。
     *
     * <p>{@code sys_ai_model} 已按 {@code sys_ai_model_user_id} 隔离，别名是「某个账号自己
     * 的模型清单」的一部分。若沿用单份全局缓存，别名会跨账号串味 —— A 给自己模型起的别名
     * 会被拿来改写 B 发出的模型名。故这里按 userId 分桶；无身份上下文（系统线程）用
     * {@link #SYSTEM_ALIAS_BUCKET} 单独一桶，只放无归属的历史行。</p>
     */
    private final Map<String, CachedAliasMap> aliasCacheByUser = new ConcurrentHashMap<>();
    /**
     * 无身份线程使用的桶名。刻意与任何真实 userId 区分开（真实 userId 不会等于此常量）。
     */
    private static final String SYSTEM_ALIAS_BUCKET = "\u0000system";
    private final Map<String, CachedDbClient> dbClientCache = new ConcurrentHashMap<>(); // db客户端缓存

    /**
     * DB 提供者 客户端缓存项。
     * @param client 客户端
     * @param builtAt builtat
     * @return 缓存db客户端的结果
     */
    private record CachedDbClient(ChatClient client, long builtAt) {
    }

    // ==================== 同步对话 ====================

    @Override
    public Map<String, Object> call(AiChatRequest request) {
        return toLegacyMap(callForResult(request));
    }

    @Override
    public AiChatResult callForResult(AiChatRequest request) {
        if (!acquireRpm(request)) {
            recordAccessLog(request, appKeyOf(request), AiUserContext.currentUserId(), 429, null, 0L);
            return AiChatResult.failed(request.getModel(), "供应商每分钟请求数已达上限，请稍后重试");
        }
        ChatClient client = resolveChatClient(request);
        if (client == null) {
            recordAccessLog(request, appKeyOf(request), AiUserContext.currentUserId(), 400, null, 0L);
            return AiChatResult.failed(request.getModel(),
                    "No available ChatClient for model: " + request.getModel());
        }
        ChatClient configured = maybeWrapAgent(configureClient(client, request), request);
        long start = System.currentTimeMillis();
        try {
            ChatSyncResponse response = configured.chatSyncWithResponse(promptOf(request));
            long end = System.currentTimeMillis();
            /**
             * enrich延迟。
             * @param response.getUsage( 响应.获取usage(
             */
            AiUsage usage = response != null ? response.getUsage() : null;
            enrichLatency(usage, start, end, 0L);
            /**
             * recordusage。
             * @param configured configured
             * @param "chat" "对话"
             * @param response 响应
             */
            recordUsage(configured, callTypeOf(request), response, AiUserContext.currentUserId(), appKeyOf(request));
            // 入站流量口径：这一笔已经出结果，按真实耗时/用量写访问日志（失败也写，见下方 catch）
            recordAccessLog(request, appKeyOf(request), AiUserContext.currentUserId(), 200, usage, end - start);
            String text = response != null && response.getText() != null ? response.getText() : "";
            // 透传响应头：客户端在同步调用里捕获，这里立刻取走并挂到请求参数上，
            // 由控制器写回自己的 HTTP 响应（SSE 不支持，见 ResponseHeaderCapture 注释）
            java.util.Map<String, String> responseHeaders =
                    com.chua.common.support.ai.chat.ResponseHeaderCapture.drain();
            if (!responseHeaders.isEmpty() && request.getParameters() != null) {
                request.getParameters().put("_responseHeaders", responseHeaders);
            }
            return AiChatResult.ok(text, resolveUsedModel(configured, request, usage), usage);
        } catch (Exception e) {
            log.error("[AiChat] call failed: model={}", request.getModel(), e);
            // 本地并发满/取消不是上游错误：分别记 429/499，避免把本地容量误算成上游故障
            int status = com.chua.common.support.ai.chat.LocalCapacityException.isCancellation(e) ? 499
                    : com.chua.common.support.ai.chat.LocalCapacityException.isLocal(e) ? 429 : 502;
            recordAccessLog(request, appKeyOf(request), AiUserContext.currentUserId(), status, null,
                    System.currentTimeMillis() - start);
            // 只取最外层 message 会把真实原因吞掉：多渠道/多账号客户端包出来的
            // 外层是「[MultiKey] 全部成员调用失败」，429 限流、鉴权失败、超时
            // 全都被报成同一句话，调用方无法判断该重试还是该换配置。
            // 这里把最底层原因一并带出，外层语义保留在最前面。
            // 同步调用同样要脱敏：rootCauseMessage 可能带出内部类名/配置文件名，
            // 只把业务可读信息下发给调用方，完整原因留在上面的 log.error。
            return AiChatResult.failed(request.getModel(),
                    AiChatErrorMessages.toUserMessage(e, request.getSessionId()));
        } finally {
            // 释放 Agent 运行时私有的 MCP 连接；直连客户端不在此关闭（可能为缓存共享实例）
            if (NpmMiddlewareChatClient.unwrap(configured) instanceof AgentChatClient agentClient) {
                agentClient.close();
            }
        }
    }

    /**
     * 取异常链最底层的可读原因。
     *
     * <p>外层包装（{@code [MultiKey] 全部成员调用失败}、{@code 对话请求失败} 等）
     * 只说明「失败了」，真正的 429 限流 / 鉴权 / 超时原因在 cause 链末端。
     * 调用方要据此决定重试还是改配置，因此必须把末端原因带出来。</p>
     *
     * @param e 原始异常
     * @return 最底层 message，缺失时回落到最外层 message
     */
    private static String rootCauseMessage(Throwable e) {
        if (e == null) {
            return "unknown";
        }
        Throwable current = e;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String root = current.getMessage();
        if (root == null || root.isBlank()) {
            root = current.getClass().getSimpleName();
        }
        String outer = e.getMessage();
        if (outer == null || outer.isBlank() || root.equals(outer)) {
            return root;
        }
        return outer + "（原因：" + root + "）";
    }

    /**
     * 取本次调用的用量记账来源。
     *
     * @param request 对话请求
     * @return 调用方声明的 callType，未声明时返回 chat
     */
    private String callTypeOf(AiChatRequest request) {
        String callType = request.getCallType();
        return callType == null || callType.isBlank() ? "chat" : callType.trim();
    }

    /**
     * 解析本次对话实际使用的模型名称。
     *
     * @param configured 已配置的客户端
     * @param request    对话请求
     * @param usage      模型回传用量，可为空
     * @return 模型名称，无法确定时为空
     */
    private String resolveUsedModel(ChatClient configured, AiChatRequest request, AiUsage usage) {
        String model = configured.getModel();
        if (model == null || model.isBlank()) {
            model = usage != null ? usage.getModel() : null;
        }
        return model == null || model.isBlank() ? request.getModel() : model;
    }

    /**
     * 探测模型是否可对话：与真实对话共用解析链路，只建客户端不发请求。
     *
     * @param model 模型名称，可为空
     * @return 探测结果
     */
    @Override
    public AiClientProbe probeChatClient(String model) {
        AiChatRequest request = new AiChatRequest();
        request.setModel(model);
        ChatClient client;
        try {
            client = resolveChatClient(request);
        } catch (Exception e) {
            log.warn("[AiChat] 探测对话客户端失败 model={}: {}", model, e.getMessage());
            return AiClientProbe.unavailable(model, "解析对话客户端失败: " + e.getMessage());
        }
        if (client == null) {
            return AiClientProbe.unavailable(request.getModel(),
                    "未找到模型 " + (model == null || model.isBlank() ? "默认客户端" : model) + " 对应的对话客户端");
        }
        if (client instanceof AggregateChatClient aggregate && aggregate.clientCount() == 0) {
            return AiClientProbe.unavailable(request.getModel(),
                    "聚合客户端未挂载任何子客户端，请在模型管理中配置提供商与密钥");
        }
        ChatClient configured = configureClient(client, request);
        ChatClientSetting setting = configured.getSetting();
        return AiClientProbe.available(configured.getModel(),
                setting != null ? setting.getProvider() : null,
                setting != null ? setting.getBaseUrl() : null,
                configured.getClass().getSimpleName());
    }

    /**
     * 把强类型结果投影为历史 Map 结构，键与顺序保持与旧实现一致。
     *
     * @param result 强类型对话结果
     * @return 兼容旧调用方的 Map
     */
    private Map<String, Object> toLegacyMap(AiChatResult result) {
        Map<String, Object> map = new LinkedHashMap<>(5);
        AiUsage usage = result.usage();
        map.put("text", result.text());
        if (!result.success()) {
            map.put("error", Map.of("message", result.errorMessage()));
        }
        map.put("promptTokens", usage != null && usage.getInputTokens() != null ? usage.getInputTokens() : 0);
        map.put("completionTokens", usage != null && usage.getOutputTokens() != null ? usage.getOutputTokens() : 0);
        map.put("totalTokens", usage != null && usage.getTotalTokens() != null ? usage.getTotalTokens() : 0);
        return map;
    }

    // ==================== 流式对话 ====================

    @Override
    public SseEmitter stream(AiChatRequest request, Consumer<String> onChunk, Consumer<String> onComplete,
                             Consumer<Throwable> onError) {
        return stream(request, onChunk, onComplete, onError, null);
    }

    @Override
    public SseEmitter stream(AiChatRequest request, Consumer<String> onChunk, Consumer<String> onComplete,
                             Consumer<Throwable> onError, Consumer<String> onThinkingChunk) {
        return streamWithUsage(request, onChunk,
                onComplete == null ? null : (reply, usage) -> onComplete.accept(reply), onError, onThinkingChunk);
    }

    @Override
    public SseEmitter streamWithUsage(AiChatRequest request, Consumer<String> onChunk,
                                      BiConsumer<String, com.chua.common.support.ai.AiUsage> onCompleteWithUsage,
                                      Consumer<Throwable> onError, Consumer<String> onThinkingChunk) {
        return streamWithUsage(request, onChunk, onCompleteWithUsage, onError, onThinkingChunk, null);
    }

    @Override
    public SseEmitter streamWithUsage(AiChatRequest request, Consumer<String> onChunk,
                                      BiConsumer<String, com.chua.common.support.ai.AiUsage> onCompleteWithUsage,
                                      Consumer<Throwable> onError, Consumer<String> onThinkingChunk,
                                      Consumer<com.chua.common.support.ai.agent.AgentTrace> onTrace) {
        return streamWithUsage(request, onChunk, onCompleteWithUsage, onError, onThinkingChunk, onTrace, null);
    }

    @Override
    public SseEmitter streamWithUsage(AiChatRequest request, Consumer<String> onChunk,
                                      BiConsumer<String, com.chua.common.support.ai.AiUsage> onCompleteWithUsage,
                                      Consumer<Throwable> onError, Consumer<String> onThinkingChunk,
                                      Consumer<com.chua.common.support.ai.agent.AgentTrace> onTrace,
                                      Consumer<List<ChatToolCallData>> onToolCall) {
        return streamWithUsage(request, onChunk, onCompleteWithUsage, onError,
                onThinkingChunk, onTrace, onToolCall, null);
    }

    @Override
    public SseEmitter streamWithUsage(AiChatRequest request, Consumer<String> onChunk,
                                      BiConsumer<String, com.chua.common.support.ai.AiUsage> onCompleteWithUsage,
                                      Consumer<Throwable> onError, Consumer<String> onThinkingChunk,
                                      Consumer<com.chua.common.support.ai.agent.AgentTrace> onTrace,
                                      Consumer<List<ChatToolCallData>> onToolCall,
                                      Consumer<com.chua.common.support.ai.agent.ConfirmationRequest> onConfirmation) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);

        // RPM 保留在编排入口；并发在真实客户端调用时取得，不再持有外观层租约。
        if (!acquireRpm(request)) {
            // 必须先走 onError：调用方（服务实例端口）只认回调，
            // 只 completeWithError 会让它永远等不到终态，客户端表现为「无响应直到超时」。
            IllegalStateException busy = new IllegalStateException(
                    "供应商每分钟请求数已达上限，请稍后重试");
            notifyError(onError, busy);
            emitter.completeWithError(busy);
            return emitter;
        }
        ChatClient configured;
        try {
            ChatClient client = resolveChatClient(request);
            if (client == null) {
                String message = "No available ChatClient for model: " + request.getModel();
                IllegalStateException missing = new IllegalStateException(message);
                log.warn("[AiChat] 无可用的对话客户端 model={}", request.getModel());
                notifyError(onError, missing);
                emitter.completeWithError(missing);
                return emitter;
            }
            configured = NpmMiddlewareChatClient.wrapIfConfigured(
                    maybeWrapAgent(configureClient(client, request), request), request,
                    npmPluginHostService, npmPluginProperties);
        } catch (Throwable e) {
            // 组装阶段（含 Agent 包装 / SPI 实例化）异常必须显式记录并经错误回调下发，
            // 否则外层 CompletableFuture 会静默吞掉，前端永远停在“工作中”
            log.error("[AiChat] 组装 Agent/客户端失败 model={}", request.getModel(), e);
            if (onError != null) {
                try {
                    onError.accept(e);
                } catch (Exception cbEx) {
                    log.debug("[ai] 错误回调执行失败，已忽略: {}", cbEx.getMessage());
                }
            }
            try {
                emitter.completeWithError(e);
            } catch (Exception cbEx) {
                log.debug("[ai] 下发错误失败，已忽略: {}", cbEx.getMessage());
            }
            return emitter;
        }
        StringBuilder fullResponse = new StringBuilder(256); // 回复长度不可预估
        final com.chua.common.support.ai.AiUsage[] lastUsage = new com.chua.common.support.ai.AiUsage[1];
        final long start = System.currentTimeMillis();
        final long[] firstTokenAt = new long[] { 0L };
        // 请求线程内捕获身份：流式回调整时在别的线程执行，届时取不到上下文
        final String usageUserId = AiUserContext.currentUserId();
        // appKey 同理必须在请求线程快照：回调里 request 参数仍可读，但口径统一在这里取
        final String usageAppKey = appKeyOf(request);
        // 思考开关在请求线程快照：推理模型可能默认产出 reasoning，
        // 未开启深度思考时必须在回调里丢弃，避免前端仍渲染思考块
        final boolean forwardThinking = Boolean.TRUE.equals(request.getThink());
        var lifecycle = new com.chua.common.support.ai.chat.ChatCall(configured, failure -> { });
        Runnable cleanup = () -> {
            if (NpmMiddlewareChatClient.unwrap(configured) instanceof AgentChatClient agentClient) agentClient.close();
        };
        // 客户端断连/超时：先取消调用生命周期，再显式取消客户端，最后释放 Agent 私有资源。
        // 顺序固定：先取消才能让仍在等待名额或读取流的线程退出，避免只关帧槽不停止上游执行。
        Runnable abort = () -> {
            if (!lifecycle.isFinished()) {
                lifecycle.cancel();
                configured.cancel();
            }
            cleanup.run();
        };
        emitter.onCompletion(abort);
        emitter.onError(error -> abort.run());
        emitter.onTimeout(() -> {
            boolean first = !lifecycle.isFinished();
            abort.run();
            if (first) {
                recordAccessLog(request, usageAppKey, usageUserId, 504, lastUsage[0],
                        System.currentTimeMillis() - start);
                notifyError(onError, new java.util.concurrent.TimeoutException("对话流已超时"));
            }
        });

        CompletableFuture.runAsync(MdcWrap.wrap(AiUserContext.capturing(() -> {
            try {
                configured.chat(promptOf(request),
                        response -> {
                            if (lifecycle.isFinished()) return;
                            if (response.getTrace() != null) {
                                com.chua.common.support.ai.agent.AgentTrace trace = response.getTrace();
                                // 经回调转发给调用方（控制器），由其下发到前端
                                if (onTrace != null) {
                                    try {
                                        onTrace.accept(trace);
                                    } catch (Exception e) {
                                        log.warn("[AiChat] trace 回调失败: {}", e.getMessage());
                                    }
                                }
                                try {
                                    emitter.send(SseEmitter.event().name("trace").data(trace));
                                } catch (Exception e) {
                                    log.warn("[AiChat] SSE trace send failed: {}", e.getMessage());
                                }
                                return;
                            }
                            if (response.getConfirmationRequest() != null) {
                                // 人工确认请求：作为独立 SSE 事件下发，前端渲染批准/拒绝卡片
                                com.chua.common.support.ai.agent.ConfirmationRequest creq =
                                        response.getConfirmationRequest();
                                if (onConfirmation != null) {
                                    try {
                                        onConfirmation.accept(creq);
                                    } catch (Exception e) {
                                        log.warn("[AiChat] confirmation 回调失败: {}", e.getMessage());
                                    }
                                }
                                try {
                                    emitter.send(SseEmitter.event()
                                            .name("confirmation")
                                            .data(creq));
                                } catch (Exception e) {
                                    log.warn("[AiChat] SSE confirmation send failed: {}", e.getMessage());
                                }
                                return;
                            }
                            if (response.getState() == com.chua.common.support.ai.chat.ChatResponse.State.STOP
                                    && lastUsage[0] == null && response.getUsage() != null) {
                                // 聚合客户端会在底层客户端的带量 STOP 之后补发一个空 STOP，
                                // 无条件覆盖会把真实用量清空，导致 sys_ai_usage 恒为 0 行
                                lastUsage[0] = response.getUsage();
                            }
                            // 思考内容分流（深度思考），不受正文为空影响；未开启时丢弃
                            String reasoning = response.getReasoningContent();
                            if (forwardThinking && StringUtils.isNotEmpty(reasoning)
                                    && onThinkingChunk != null) {
                                try {
                                    onThinkingChunk.accept(reasoning);
                                } catch (Exception e) {
                                    log.debug("[ai] 回调执行失败，已忽略: {}", e.getMessage());
                                }
                            }
                            // 工具调用增量分流（函数调用），与正文相互独立
                            List<ChatToolCallData> toolCalls = response.getToolCalls();
                            if (CollectionUtils.isNotEmpty(toolCalls) && onToolCall != null) {
                                try {
                                    onToolCall.accept(toolCalls);
                                } catch (Exception e) {
                                    log.warn("[AiChat] toolCall 回调失败: {}", e.getMessage());
                                }
                            }
                            String chunk = response.getContent() != null ? response.getContent() : "";
                            if (chunk.isEmpty()) {
                                return;
                            }
                            if (firstTokenAt[0] == 0L) {
                                firstTokenAt[0] = System.currentTimeMillis();
                            }
                            fullResponse.append(chunk);
                            try {
                                emitter.send(SseEmitter.event().name("message").data(chunk));
                            } catch (Exception e) {
                                log.warn("[AiChat] SSE send failed: {}", e.getMessage());
                            }
                            if (onChunk != null) {
                                try {
                                    onChunk.accept(chunk);
                                } catch (Exception e) {
                                    log.debug("[ai] 回调执行失败，已忽略: {}", e.getMessage());
                                }
                            }
                        },
                        () -> {
                            if (!lifecycle.finish(null)) return;
                            String reply = fullResponse.toString();
                            if (lastUsage[0] != null) {
                                try {
                                    enrichLatency(lastUsage[0], start, System.currentTimeMillis(), firstTokenAt[0]);
                                    if (lastUsage[0].getModel() == null) {
                                        lastUsage[0].setModel(request.getModel());
                                    }
                                    if (lastUsage[0].getProvider() == null) {
                                        lastUsage[0].setProvider(request.getProvider());
                                    }
                                    recordStreamUsage(lastUsage[0], usageUserId, request.getUsageSource(), usageAppKey);
                                } catch (Throwable e) {
                                    // 计量落库失败不得连带丢弃回复：本轮答案已经生成
                                    log.error("[AiChat] 流式计量落库失败: model={}, userId={}",
                                            request.getModel(), usageUserId, e);
                                }
                            }
                            // 入站流量：流结束才拿到真实用量，日志按终态写一行
                            recordAccessLog(request, usageAppKey, usageUserId, 200, lastUsage[0],
                                    System.currentTimeMillis() - start);
                            if (onCompleteWithUsage != null) {
                                try {
                                    onCompleteWithUsage.accept(reply, lastUsage[0]);
                                } catch (Exception e) {
                                    log.error("[AiChat] 完成回调异常（回复已生成但未落库/未推送）: model={}",
                                            request.getModel(), e);
                                }
                            }
                            // Agent 运行时私有 MCP 连接在流结束后释放
                            cleanup.run();
                            emitter.complete();
                        },
                        error -> {
                            if (!lifecycle.finish(error)) return;
                            log.error("[AiChat] stream error: model={}", request.getModel(), error);
                            int status = com.chua.common.support.ai.chat.LocalCapacityException.isCancellation(error) ? 499
                                    : com.chua.common.support.ai.chat.LocalCapacityException.isLocal(error) ? 429 : 502;
                            recordAccessLog(request, usageAppKey, usageUserId, status, lastUsage[0],
                                    System.currentTimeMillis() - start);
                            if (onError != null) {
                                try {
                                    onError.accept(error);
                                } catch (Exception e) {
                                    log.debug("[ai] 回调执行失败，已忽略: {}", e.getMessage());
                                }
                            }
                            // 出错同样释放 Agent 私有连接，避免 stdio 进程泄漏
                            cleanup.run();
                            emitter.completeWithError(error);
                        }, lifecycle
                );
            } catch (Throwable e) {
                if (!lifecycle.finish(e)) return;
                log.error("[AiChat] stream failed: model={}", request.getModel(), e);
                if (onError != null) {
                    try {
                        onError.accept(e);
                    } catch (Exception ex) {
                        log.debug("[AiChat] 错误回调执行失败，已忽略: {}", ex.getMessage());
                    }
                }
                // 兜底：启动/订阅阶段异常也要释放 Agent 私有连接
                cleanup.run();
                emitter.completeWithError(e);
            }
        })));

        return emitter;
    }

    /**
     * 取得供应商每分钟配额；并发所有权不在外观层。
     *
     * <p>未配置（或配成 0）时直接放行，几乎零开销；配了才真的等待配额。
     * 最多等 2 秒，等不到返回 {@code false}，由调用方回「供应商繁忙」。</p>
     *
     * @param request 对话请求
     * @return 是否放行本次请求
     */
    private boolean acquireRpm(AiChatRequest request) {
        ModelClientResolver.ThrottleSpec spec = null;
        try {
            spec = modelClientResolver.throttleOf(request.getModel());
        } catch (Exception e) {
            log.debug("[AiChat] 读取供应商限流配置失败: {}", e.getMessage());
        }
        if (spec == null) {
            return true;
        }
        return ProviderThrottle.tryAcquireRpm(spec.providerId(), spec.rpm(), 2000L);
    }

    @Override
    public ChatClient prepareConfigured(AiChatRequest request) {
        ChatClient base = resolveChatClient(request);
        if (base == null) {
            return null;
        }
        return maybeWrapAgent(configureClient(base, request), request);
    }

    @Override
    public SseEmitter resume(AiChatRequest request, String replyId,
                             List<com.chua.common.support.ai.agent.ConfirmationDecision> decisions) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);

        ChatClient configured;
        try {
            ChatClient client = resolveChatClient(request);
            if (client == null) {
                emitter.completeWithError(new IllegalStateException(
                        "No available ChatClient for model: " + request.getModel()));
                return emitter;
            }
            configured = maybeWrapAgent(configureClient(client, request), request);
        } catch (Throwable e) {
            log.error("[AiChat] resume组装失败 model={}", request.getModel(), e);
            emitter.completeWithError(e);
            return emitter;
        }

        if (!(configured instanceof AgentChatClient wrapper)) {
            emitter.completeWithError(new IllegalStateException(
                    "当前会话不是 Agent 运行时，无法处理人工确认恢复"));
            return emitter;
        }

        final StringBuilder fullResponse = new StringBuilder(256);
        final AiUsage[] lastUsage = new AiUsage[1];
        final long start = System.currentTimeMillis();
        final long[] firstTokenAt = {0L};
        final String usageUserId = AiUserContext.currentUserId();
        final String usageAppKey = appKeyOf(request);
        final boolean forwardThinking = Boolean.TRUE.equals(request.getThink());

        CompletableFuture.runAsync(MdcWrap.wrap(AiUserContext.capturing(() -> {
            try {
                wrapper.resume(replyId, decisions,
                        response -> {
                            if (response.getTrace() != null) {
                                try {
                                    emitter.send(SseEmitter.event()
                                            .name("trace").data(response.getTrace()));
                                } catch (Exception e) {
                                    log.warn("[AiChat] resume trace send failed: {}", e.getMessage());
                                }
                                return;
                            }
                            if (response.getConfirmationRequest() != null) {
                                try {
                                    emitter.send(SseEmitter.event()
                                            .name("confirmation")
                                            .data(response.getConfirmationRequest()));
                                } catch (Exception e) {
                                    log.warn("[AiChat] resume confirmation send failed: {}", e.getMessage());
                                }
                                return;
                            }
                            if (response.getState() == ChatResponse.State.STOP
                                    && lastUsage[0] == null && response.getUsage() != null) {
                                lastUsage[0] = response.getUsage();
                            }
                            String reasoning = response.getReasoningContent();
                            if (forwardThinking && StringUtils.isNotEmpty(reasoning)) {
                                try {
                                    emitter.send(SseEmitter.event().name("thinking").data(reasoning));
                                } catch (Exception e) {
                                    log.debug("[ai] 回调执行失败，已忽略: {}", e.getMessage());
                                }
                            }
                            String chunk = response.getContent() != null ? response.getContent() : "";
                            if (chunk.isEmpty()) {
                                return;
                            }
                            if (firstTokenAt[0] == 0L) {
                                firstTokenAt[0] = System.currentTimeMillis();
                            }
                            fullResponse.append(chunk);
                            try {
                                emitter.send(SseEmitter.event().name("message").data(chunk));
                            } catch (Exception e) {
                                log.warn("[AiChat] resume message send failed: {}", e.getMessage());
                            }
                        },
                        () -> {
                            if (lastUsage[0] != null) {
                                try {
                                    enrichLatency(lastUsage[0], start,
                                            System.currentTimeMillis(), firstTokenAt[0]);
                                    if (lastUsage[0].getModel() == null) {
                                        lastUsage[0].setModel(request.getModel());
                                    }
                                    if (lastUsage[0].getProvider() == null) {
                                        lastUsage[0].setProvider(request.getProvider());
                                    }
                                    recordStreamUsage(lastUsage[0], usageUserId, request.getUsageSource(), usageAppKey);
                                } catch (Throwable e) {
                                    log.error("[AiChat] resume计量落库失败: model={}", request.getModel(), e);
                                }
                            }
                            recordAccessLog(request, usageAppKey, usageUserId, 200, lastUsage[0],
                                    System.currentTimeMillis() - start);
                            wrapper.close();
                            emitter.complete();
                        },
                        error -> {
                            log.error("[AiChat] resume error: model={}", request.getModel(), error);
                            wrapper.close();
                            emitter.completeWithError(error);
                        });
            } catch (Throwable e) {
                log.error("[AiChat] resume failed: model={}", request.getModel(), e);
                wrapper.close();
                emitter.completeWithError(e);
            }
        })));

        return emitter;
    }

    // ==================== 模型列表 ====================

    @Override
    public List<String> models(Integer groupId) {
        Set<String> available = new LinkedHashSet<>(chatClientRegistry.getModels());
        for (SysAccountChannel channel : channelService.listEnabled()) {
            for (SysAccountChannelModel model : channelModelService.listEnabled(channel.getProviderId())) {
                if (model.getModel() != null && !model.getModel().isBlank()
                        && model.getCapabilities() != null && model.getCapabilities().stream()
                        .anyMatch(capability -> "chat".equalsIgnoreCase(String.valueOf(capability.get("task"))))) {
                    available.add(channel.getProviderId() + ":" + model.getModel());
                }
            }
        }
        List<String> all = new ArrayList<>(available);
        if (groupId == null) {
            return all;
        }
        Set<String> scope = groupModelScope(groupId);
        if (scope == null) {
            // 分组未配置模型清单：沿用历史行为（不限），避免老分组被一键清空
            return all;
        }
        List<String> out = new ArrayList<>();
        for (String code : all) {
            if (code != null && scope.contains(code.trim().toLowerCase(Locale.ROOT))) {
                out.add(code);
            }
        }
        return out;
    }

    @Override
    public Set<String> groupModelScope(Integer groupId) {
        if (groupId == null) {
            return null;
        }
        SysAiGroup group = sysAiGroupMapper.selectById(groupId);
        if (group == null || group.getStatus() == null || group.getStatus() != 1) {
            // 分组不存在 / 已停用：一个模型都不给，而不是「不限」
            return Collections.emptySet();
        }
        LinkedHashSet<String> scope = new LinkedHashSet<>();
        for (String code : parseGroupModels(sysAiGroupMapper.selectGroupModels(groupId))) {
            scope.add(code.trim().toLowerCase(Locale.ROOT));
        }
        if (!scope.isEmpty()) {
            return scope;
        }
        // 兼容老数据：分组清单为空时，回退到 sys_ai_group_model 关联表（按模块 ID 指向的模型）
        return legacyGroupModelScope(groupId);
    }

    /**
     * 解析 {@code sys_ai_group.sys_ai_group_models}：库里的写法既有 JSON 数组，也有逗号串。
     *
     * @param raw 原始串，可为 null
     * @return 模型编码列表（去空白、去空项），不会为 null
     */
    private List<String> parseGroupModels(String raw) {
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>();
        String trimmed = raw.trim();
        if (trimmed.startsWith("[")) {
            try {
                List<?> parsed = Json.fromJson(trimmed, List.class);
                if (parsed != null) {
                    for (Object item : parsed) {
                        if (item != null && !String.valueOf(item).isBlank()) {
                            list.add(String.valueOf(item).trim());
                        }
                    }
                }
                return list;
            } catch (Exception e) {
                log.warn("[AiChat] 分组模型清单解析失败，按逗号串处理: {}", e.getMessage());
            }
        }
        for (String part : trimmed.split(",")) {
            String v = part.trim();
            if (!v.isEmpty()) {
                list.add(v);
            }
        }
        return list;
    }

    /**
     * 老口径分组模型：{@code sys_ai_group_model} 关联到的模块（{@code sys_ai_module}）的模型编码。
     *
     * <p>该关联表早已没有写入方，只有历史库还留着行，所以只在分组清单为空时才走这里；
     * 查询无行即视为「不限」，保持老分组的行为不变。</p>
     *
     * @param groupId 分组标识
     * @return 模型编码集合（小写）；关联表无行时返回 {@code null}
     */
    private Set<String> legacyGroupModelScope(Integer groupId) {
        List<String> codes;
        try {
            codes = sysAiGroupModelMapper.selectGroupModelCodes(groupId);
        } catch (Exception e) {
            log.warn("[AiChat] 读取分组模型关联失败，按不限制处理: {}", e.getMessage());
            return null;
        }
        if (CollectionUtils.isEmpty(codes)) {
            return null;
        }
        Set<String> scope = new LinkedHashSet<>();
        for (String code : codes) {
            if (code != null && !code.isBlank()) {
                scope.add(code.trim().toLowerCase(Locale.ROOT));
            }
        }
        return scope.isEmpty() ? null : scope;
    }

    // ==================== 模型定义 ====================

    @Override
    public List<ModelDefinition> modelDefinitions(Integer groupId) {
        Map<String, ModelDefinition> definitions = new LinkedHashMap<>();
        for (ModelDefinition definition : chatClientRegistry.getModelDefinitions()) {
            if (definition.getId() != null) {
                definitions.put(definition.getId().toLowerCase(Locale.ROOT), definition);
            }
        }
        List<ModelDefinition> available = new ArrayList<>();
        for (String id : models(groupId)) {
            ModelDefinition definition = definitions.get(id.toLowerCase(Locale.ROOT));
            available.add(definition != null ? definition : ModelDefinition.builder()
                    .id(id).name(id).capabilities(List.of("chat")).build());
        }
        return available;
    }

    // ==================== 内部方法 ====================

    /**
     * 解析对话 对话客户端。
     *
     * <p>优先按请求模型名从 DB 动态构建（支持每个提供商独立代理），
     * DB 未命中时回退注册中心按模型/提供商/默认顺序查找。</p>
     *
     * @param request 对话请求
     * @return 底层 对话客户端，找不到返回 空
     */
    private ChatClient resolveChatClient(AiChatRequest request) {
        String model = resolveModelAlias(request.getModel());
        if (model != null && !model.equals(request.getModel())) {
            log.info("[AiChat] 模型别名映射: {} -> {}", request.getModel(), model);
            request.setModel(model);
        }
        // 安全网：请求里若还带着 <providerId>:<model> 限定名（系统默认模型就是这种存法，
        // 也有调用方直接透传前端 model.id），在此拆开。拆不出供应商时保持原样，
        // 交给后面的按名反查 + 告警处理，不要静默丢前缀。
        String modelProviderId = request.getProviderId();
        if (model != null && model.contains(":")) {
            int colon = model.indexOf(':');
            String prefix = model.substring(0, colon).trim();
            String bare = model.substring(colon + 1).trim();
            if (!prefix.isEmpty() && !bare.isEmpty()) {
                // 已限定供应商时，冒号属于模型名本身（如 OpenRouter 的 :free 后缀），不拆分
                if (modelProviderId != null && !modelProviderId.isBlank()) {
                    log.info("[AiChat] 已限定供应商 {}，模型名 {} 保持原样（冒号属于模型名）",
                            modelProviderId, model);
                } else {
                    // 未限定供应商时，只在 prefix 确实是已注册供应商 ID 时才拆分；
                    // 否则冒号可能是模型名的一部分（如 OpenRouter inclusionai/ling-3.2-flash:free）
                    SysAccountChannel prefixProvider = channelService.find(prefix);
                    if (prefixProvider != null) {
                        modelProviderId = prefix;
                        request.setProviderId(modelProviderId);
                        log.info("[AiChat] 限定名拆分 {} -> 供应商={} 模型={}", model, modelProviderId, bare);
                        model = bare;
                        request.setModel(bare);
                    } else {
                        log.info("[AiChat] 冒号前缀 {} 不是已知供应商 ID，跳过拆分，模型名保持原样: {}",
                                prefix, model);
                    }
                }
            }
        }
        String provider = request.getProvider();

        if (model != null && !model.isBlank()) {
            // 免费渠道供应商：使用 FreeChannelChatClient 路由 + 429 failover
            // 跳过按模型名反查 DB provider（否则会命中 KILO/EAC 的直连客户端，绕过路由）
            if (provider != null && ProviderRouteTargets.isFreeChannel(provider)) {
                SysAccountChannel freeProvider = findFreeChannelProvider();
                if (freeProvider != null) {
                    ChatClient freeClient = getCachedDbClient(freeProvider, model);
                    if (freeClient != null) {
                        return freeClient;
                    }
                }
            }
            SysAccountChannel dbProvider = resolveDbProviderByModel(model, modelProviderId);
            if (dbProvider != null) {
                ChatClient dbClient = getCachedDbClient(dbProvider, model);
                if (dbClient != null) {
                    if (request.getProvider() == null || request.getProvider().isBlank()) {
                        request.setProvider(dbProvider.getProviderId());
                    }
                    return dbClient;
                }
                // 路由组构建失败（成员为空/成员供应商停用/成员都没可用 Key）时，
                // 绝不能继续回落到注册中心：那里的默认客户端会把组名当模型名发上游，
                // 上游再按自己的订阅分组判一句 "Model <组名> is not available ..."，
                // 用户看到的就成了一个和所选模型无关的 404。这里直接判为不可用。
                if (ProviderRouteTargets.isRouterGroup(dbProvider.getPlatform())) {
                    log.error("[AiChat] 路由组无可用的成员客户端，拒绝回落默认客户端 provider={} name={} model={}",
                            dbProvider.getProviderId(), dbProvider.getName(), model);
                    return null;
                }
            }
        }

        if (model != null && !model.isBlank()) {
            ChatClient client = chatClientRegistry.getByModel(model);
            if (client != null) {
                return client;
            }
        }
        if (provider != null && !provider.isBlank()) {
            ChatClient client = chatClientRegistry.getByProvider(provider);
            if (client != null) {
                return client;
            }
        }
        return chatClientRegistry.getDefault();
    }

    /**
     * 查找免费渠道供应商（FREE-CHANNEL）。
     *
     * @return 免费渠道 供应商；未找到返回 {@code null}
     */
    private SysAccountChannel findFreeChannelProvider() {
        try {
            return channelService.find("FREE-CHANNEL");
        } catch (Exception e) {
            log.debug("[AiChat] 未找到免费渠道供应商: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 按模型名查询 DB 中启用的 提供者 配置。
     *
     * @param model 模型名称
     * @return DB 中启用的 提供者，未命中返回 空
     */
    /**
     * 解析模型别名：若请求模型名命中 sys_ai_model.sys_ai_model_aliases 中的某个别名，
     * 则返回其对应的主模型 code；否则原样返回。
     *
     * <p>映射表带 5 分钟 TTL 缓存，避免每次对话都全表扫描模型定义。</p>
     * @param model 请求模型名（可为空）
     * @return 主模型 code 或原模型名
     */
    private String resolveModelAlias(String model) {
        if (model == null || model.isBlank()) {
            return model;
        }
        Map<String, String> map = loadAliasMap();
        String resolved = map.get(model);
        return resolved != null && !resolved.isBlank() ? resolved : model;
    }

    /**
     * 加载别名→主模型映射（**按账号分桶** + TTL 缓存）。
     *
     * <p>桶的取法：管理员与普通账号都只取自己名下的模型（管理员也不跨账号取别名 ——
     * 别名参与的是「改写谁发出的模型名」，跨账号取只会互相污染）；
     * 无身份上下文（系统线程/异步线程丢上下文）走独立桶，只加载无归属的历史行。</p>
     *
     * @return 只读映射，永不返回空
     */
    private Map<String, String> loadAliasMap() {
        String bucket = resolveAliasBucket();
        long now = System.currentTimeMillis();
        CachedAliasMap cached = aliasCacheByUser.get(bucket);
        if (cached != null && (now - cached.loadedAt) < ALIAS_CACHE_TTL_MILLIS) {
            return cached.map;
        }
        synchronized (aliasCacheByUser) {
            cached = aliasCacheByUser.get(bucket);
            if (cached != null && (System.currentTimeMillis() - cached.loadedAt) < ALIAS_CACHE_TTL_MILLIS) {
                return cached.map;
            }
            Map<String, String> map = new HashMap<>(64); // 别名数量不可预估
            boolean loadFailed = false;
            try {
                String owner = SYSTEM_ALIAS_BUCKET.equals(bucket) ? null : bucket;
                List<SysAiModel> models = aiModelMapper.selectList(
                        new LambdaQueryWrapper<SysAiModel>()
                                .eq(SysAiModel::getModelEnabled, true)
                                // owner 为 null（系统桶）时只取无归属历史行；
                                // 否则用 isNull 明确排除，避免把无主行混进任何人的别名表
                                .eq(owner != null, SysAiModel::getUserId, owner)
                                .isNull(owner == null, SysAiModel::getUserId));
                for (SysAiModel m : models) {
                    String code = m.getModelCode();
                    if (code == null || code.isBlank()) {
                        continue;
                    }
                    List<String> aliases = parseAliases(m.getModelAliases());
                    if (aliases != null) {
                        for (String alias : aliases) {
                            if (alias != null && !alias.isBlank()) {
                                map.putIfAbsent(alias.trim(), code.trim());
                            }
                        }
                    }
                }
            } catch (Exception e) {
                loadFailed = true;
                log.warn("[AiChat] 加载模型别名映射失败: bucket={}, {}", bucket, e.getMessage());
            }
            // 加载失败时宁可继续用旧值，也不要把一份空表当成功写进去（否则别名会「凭空消失」）
            if (loadFailed && cached != null) {
                return cached.map;
            }
            aliasCacheByUser.put(bucket, new CachedAliasMap(map, now));
            log.info("[AiChat] 已加载模型别名映射 bucket={} 共 {} 条", bucket, map.size());
            return map;
        }
    }

    /**
     * 解析当前别名缓存桶：无身份上下文时返回系统桶。
     * @return 返回值
    */
    private String resolveAliasBucket() {
        try {
            String userId = AiUserContext.currentUserId();
            return (userId == null || userId.isBlank()) ? SYSTEM_ALIAS_BUCKET : userId;
        } catch (Exception e) {
            return SYSTEM_ALIAS_BUCKET;
        }
    }

    /**
     * 别名映射缓存项（按账号分桶）。
     *
     * @param map      别名 → 主模型 code
     * @param loadedAt 加载时刻（毫秒）
     */
    private record CachedAliasMap(Map<String, String> map, long loadedAt) {
    }

    /**
     * 解析Aliases。
     *
     * @param content 内容，不允许为 null
     * @return 结果列表，无数据时为空列表
     */
    private List<String> parseAliases(String content) {
        if (content == null || content.isBlank()) {
            return new java.util.ArrayList<>();
        }
        try {
            if (content.trim().startsWith("[")) {
                @SuppressWarnings("unchecked")
                List<String> list = Json.fromJson(content, List.class);
                return list != null ? list : new java.util.ArrayList<>();
            }
            return java.util.Arrays.stream(content.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        } catch (Exception e) {
            return java.util.Arrays.stream(content.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
    }

    /**
     * 解析Db提供者By模型。
     *
     * <p>{@code providerIdHint} 来自请求里已限定的供应商（前端模型下拉的
     * {@code <providerId>:<model>} 拆分而来）。有它就只认这一家；没有它才按模型名反查。
     * 不同供应商允许同名模型，反查命中哪一行由数据库决定，所以命中多行时必须显式告警 ——
     * 否则用户选了 A 家却发到 B 家接口，B 家的配额/订阅报错会原样冒进 A 家的会话。</p>
     *
     * @param model          模型，不允许为 null
     * @param providerIdHint 供应商标识（可空）
     * @return SysAi提供者 对象
     */
    private SysAccountChannel resolveDbProviderByModel(String model, String providerIdHint) {
        if (model == null || model.isBlank()) {
            return null;
        }
        try {
            List<SysAccountChannelModel> candidates;
            if (providerIdHint != null && !providerIdHint.isBlank()) {
                SysAccountChannelModel matched = channelModelService.findEnabled(providerIdHint, model);
                candidates = matched == null ? List.of() : List.of(matched);
                if (candidates.isEmpty()) {
                    // 路由组没有自己的模型行（成员全在模型库里），按 providerId 精确命中即返回；
                    // 否则会掉进下面的「按模型名反查」，反查不到任何行 → 会话报找不到模型。
                    SysAccountChannel grouped = channelService.find(providerIdHint);
                    if (grouped != null && Boolean.TRUE.equals(grouped.getEnabled())
                            && ProviderRouteTargets.isRouterGroup(grouped.getPlatform())) {
                        log.info("[AiChat] 路由 model={} -> 路由组供应商={}({})",
                                model, grouped.getProviderId(), grouped.getPlatform());
                        return grouped;
                    }
                    log.warn("[AiChat] 供应商 {} 下未找到启用的模型 {}，回退按模型名反查", providerIdHint, model);
                }
            } else {
                candidates = channelModelService.listEnabledByModel(model);
                if (candidates.isEmpty()) {
                    // 路由组在模型面板里只暴露一条「组名即模型」的虚拟模型
                    // （见 ApiProviderController#routerGroupVirtualModel），它没有 provider_model 行。
                    // 这里按组名/组 ID 命中路由组供应商；否则调用方会继续回落到注册中心的默认客户端，
                    // 把「路由组」当成模型名发给上游，上游回一句 "Model 路由组 is not available ..."，
                    // 用户看到的就是这个 404（与所选模型毫无关系）。
                    SysAccountChannel grouped = findEnabledRouterGroup(model);
                    if (grouped != null) {
                        log.info("[AiChat] 路由 model={} -> 路由组供应商={}({})（按组名命中）",
                                model, grouped.getProviderId(), grouped.getPlatform());
                        return grouped;
                    }
                }
                if (candidates.size() > 1) {
                    log.warn("[AiChat] 模型 {} 在 {} 个供应商下同名（{}），请求未指定供应商，取第一家；"
                                    + "若这不符合预期，请让调用方传 <providerId>:<model> 限定名",
                            model, candidates.size(),
                            candidates.stream().map(SysAccountChannelModel::getProviderId).toList());
                }
            }
            for (SysAccountChannelModel pm : candidates) {
                SysAccountChannel provider = channelService.find(pm.getProviderId());
                if (provider != null && Boolean.TRUE.equals(provider.getEnabled())) {
                    log.info("[AiChat] 路由 model={} -> 供应商={}({}) baseUrl={}",
                            model, provider.getProviderId(), provider.getPlatform(), provider.getBaseUrl());
                    return provider;
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("[AiChat] 解析 DB provider 失败 model={}: {}", model, e.getMessage());
            return null;
        }
    }

    /**
     * 按「组名或组 ID」查找启用的路由组供应商。
     *
     * <p>前端对路由组只暴露一条虚拟模型（模型名 = 组名），它不对应任何
     * {@code sys_account_channel_model} 行。这里负责把它还原成路由组供应商，
     * 避免落到默认客户端后把组名当模型名发上游。</p>
     *
     * @param model 模型名（也可能是路由组 ID）
     * @return 启用的路由组供应商；未命中返回 {@code null}
     */
    private SysAccountChannel findEnabledRouterGroup(String model) {
        if (model == null || model.isBlank()) {
            return null;
        }
        try {
            SysAccountChannel byId = channelService.find(model);
            if (byId != null && Boolean.TRUE.equals(byId.getEnabled())
                    && ProviderRouteTargets.isRouterGroup(byId.getPlatform())) {
                return byId;
            }
            List<SysAccountChannel> groups = channelService.listEnabledByName(model);
            for (SysAccountChannel group : groups) {
                if (ProviderRouteTargets.isRouterGroup(group.getPlatform())) {
                    return group;
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("[AiChat] 按组名解析路由组失败 model={}: {}", model, e.getMessage());
            return null;
        }
    }

    /**
     * 从 DB 提供者 动态构建带代理的 对话客户端。
     *
     * <p>支持多 AppKey：聚合 provider 级凭证（{@code api_keys} 数组 / {@code apiKey}）
     * 与其所有 connection 级凭证中的全部可用密钥。单密钥时直接构建普通客户端；
     * 多密钥时每个密钥构建一个客户端并以 {@link AggregateChatClient}（failover 策略）
     * 聚合，某密钥 401/429/额度耗尽时自动切换下一密钥。</p>
     *
     * @param provider DB 提供者 配置
     * @param model    模型名称
     * @return 底层 对话客户端，构建失败返回 空
     */
    private ChatClient buildProviderChatClient(SysAccountChannel provider, String model) {
        try {
            // 统一入口：路由组、单 Key、多 Key 全部交给 ModelClientResolver。
            // Key 的轮换、失败与冷却都在 MultiKeyChatClient 内部处理，
            // 这里不再自己收集 Key、也不再自己组 AggregateChatClient。
            return modelClientResolver.resolve(provider.getProviderId() + ":" + model);
        } catch (Exception e) {
            log.warn("[AiChat] 构建 DB ChatClient 失败 provider={} model={}: {}",
                    provider.getProviderId(), model, e.getMessage());
            return null;
        }
    }

    /**
     * 应用请求级参数（模型/系统提示词/温度/最大 令牌/历史/思考/搜索）到客户端。
     *
     * @param client  客户端
     * @param request 对话请求
     * @return 配置后的客户端
     */
    private ChatClient configureClient(ChatClient client, AiChatRequest request) {
        ChatClient c = client;
        // 分组默认角色必须赶在 system 下发之前落进 request：
        // 调用方显式给了提示词（或消息里自带 system）时它不生效，交给调用方。
        applyGroupDefaultRole(request);
        if (request.getModel() != null && !request.getModel().isBlank()) {
            c = c.model(request.getModel());
        }
        String system = request.getSystemPrompt();
        if (system != null && !system.isBlank()) {
            c = c.system(system);
        }
        // 技能不再在 facade 手动拼 system：解析出正文块后交由客户端内部并入 system
        String skills = "";
        if (Boolean.TRUE.equals(request.getUseSkill())
                && (AiUserContext.isAdmin() || isUserToolAccessAllowed())) {
            List<String> pickedNames = request.getSkillNames();
            skills = (CollectionUtils.isNotEmpty(pickedNames))
                    ? chatSkillSupport.promptBlock(pickedNames)
                    : chatSkillSupport.promptBlock();
        }
        // 客户端按 提供者::模型 缓存复用，技能块是实例字段：每轮必须显式写入，空串即清除上一轮残留
        c = c.skillPrompt(skills);
        if (!skills.isBlank()) {
            log.info("[ChatSkill] 技能交由客户端内部注入，长度={} 字符，显式选中={}",
                    skills.length(), request.getSkillNames() != null && !request.getSkillNames().isEmpty());
        }
        if (request.getTemperature() != null) {
            c = c.temperature(request.getTemperature());
        }
        if (request.getMaxTokens() != null) {
            c = c.maxTokens(request.getMaxTokens());
        }
         if (request.getTopP() != null) {
             c = c.topP(request.getTopP());
         }
         if (request.getFrequencyPenalty() != null) {
             c = c.extraBody(java.util.Map.of("frequency_penalty", request.getFrequencyPenalty()));
         }
        // 思考开关必须显式下发：客户端按 提供者::模型 缓存复用，
        // 只在开启时写 true 会让上一轮的思考状态残留到未开启的请求
        boolean thinkOn = Boolean.TRUE.equals(request.getThink());
        c = c.thinking(thinkOn);
        if (thinkOn && request.getParameters() != null && request.getParameters().get("thinking_effort") != null) {
            c = c.thinkingEffort(String.valueOf(request.getParameters().get("thinking_effort")));
        }
        if (Boolean.TRUE.equals(request.getSearch())) {
            c = c.smartSearch(true);
        }
        // 工具（函数调用）定义与选择策略透传
        if (request.getTools() != null && !request.getTools().isEmpty()) {
            c = c.tools(request.getTools());
        }
        if (request.getToolChoice() != null && !request.getToolChoice().isBlank()) {
            c = c.toolChoice(request.getToolChoice());
        }
        // 启用流式
        c = c.stream(Boolean.TRUE.equals(request.getStream()));
        if (request.getImageUrls() != null) {
            for (String imageUrl : request.getImageUrls()) {
                if (imageUrl != null && !imageUrl.isBlank()) {
                    c = c.addImage(imageUrl);
                }
            }
        }
        if (request.getMessages() != null && !request.getMessages().isEmpty()) {
            List<ChatMessage> history = new ArrayList<>(8); // 历史消息数量不可预估
            for (Map<String, Object> msg : request.getMessages()) {
                String role = msg.get("role") != null ? msg.get("role").toString() : "user";
                String content = msg.get("content") != null ? msg.get("content").toString() : "";
                ChatMessage.ChatMessageBuilder messageBuilder =
                        ChatMessage.builder().role(role).content(content);
                // tool 角色关联 tool_call_id
                if (msg.get("tool_call_id") != null) {
                    messageBuilder.toolCallId(msg.get("tool_call_id").toString());
                }
                // assistant 携带的 tool_calls（OpenAI 形态：{id,function:{name,arguments}}）
                Object rawToolCalls = msg.get("tool_calls");
                if (rawToolCalls instanceof List<?> toolCallList && !toolCallList.isEmpty()) {
                    List<com.chua.common.support.ai.chat.ChatToolCallData> toolCalls = new ArrayList<>();
                    for (Object item : toolCallList) {
                        if (item instanceof Map<?, ?> toolCallMap) {
                            com.chua.common.support.ai.chat.ChatToolCallData.ChatToolCallDataBuilder tb =
                                    com.chua.common.support.ai.chat.ChatToolCallData.builder();
                            if (toolCallMap.get("id") != null) {
                                tb.id(toolCallMap.get("id").toString());
                            }
                            Object fn = toolCallMap.get("function");
                            if (fn instanceof Map<?, ?> functionMap) {
                                if (functionMap.get("name") != null) {
                                    tb.name(functionMap.get("name").toString());
                                }
                                if (functionMap.get("arguments") != null) {
                                    tb.arguments(functionMap.get("arguments").toString());
                                }
                            }
                            toolCalls.add(tb.build());
                        }
                    }
                    if (!toolCalls.isEmpty()) {
                        messageBuilder.toolCalls(toolCalls);
                    }
                }
                history.add(messageBuilder.build());
            }
            c = c.history(history);
        }
        return c;
    }

    /**
     * 会话统一包装为 Agent 运行时客户端。
     *
     * <p>管理员与普通账号都走 Agent —— 统一之后大家才有各自的工作间
     * （{@code <基路径>/<账号>}）。差别只在工具：</p>
     * <ul>
     *   <li><b>管理员</b>：按角色 settings.plugins 启用 MCP / 子代理 / 本地工具，
     *       且<b>不受</b>「普通账号工具权限」开关影响；</li>
     *   <li><b>普通账号</b>：开关关闭（默认）时插件集合整体清空，只建 agent、不给工具；
     *       开关打开后才按角色配置启用。</li>
     * </ul>
     * <p>请求 mode=plan 时首轮即进入只读规划。</p>
     *
     * @param configured 已完成参数配置的直连客户端
     * @param request    对话请求（携带 roleSettings、mode）
     * @return Agent 包装客户端或原直连客户端
     */
    private ChatClient maybeWrapAgent(ChatClient configured, AiChatRequest request) {
        // 实例端口（/v1 协议网关）是程序化透传：调用方没有业务会话，也没有工作间。
        // 这类请求若走 Agent 运行时，会为每一次 API 调用拉起 opencode 子进程
        // （首启慢到调用方超时；实测 OpenAI/Claude 端口 15s 无任何出字），
        // 而协议网关要的只是上游模型的直答。usageSource=service 由
        // ServiceInstanceManager 和主协议控制器在适配层写入这一来源标记，
        // 见到它就直连上游，AI 控制台的会话/工具行为不受影响。
        if ("service".equals(request.getUsageSource())) {
            return configured;
        }
        boolean admin = AiUserContext.isAdmin();

        // 平台级运行时基线（配置中心 → Agent 配置）。会话底层就是 Agent，
        // 这一组决定 MCP/子代理/默认技能/记忆体/规划/工具轮数/Token 预算的基线；
        // 默认值全部为「不接管」，因此不配置时行为与改造前完全一致。
        AgentRuntimeProfile profile = AgentRuntimeProfile.resolve(globalSettingService);
        SysAiAgent selectedManaged = profile.agentName() == null ? null
                : managedAgentService.findAgentByName(profile.agentName());
        if (selectedManaged != null) {
            if (!Boolean.TRUE.equals(selectedManaged.getEnabled())) {
                throw new IllegalArgumentException("所选 Agent 已停用: " + selectedManaged.getName());
            }
            profile = AgentRuntimeProfile.fromManaged(selectedManaged);
        } else if (request.getDecisionProviderId() != null && !request.getDecisionProviderId().isBlank()) {
            AgentExecutionSettings settings = profile.execution();
            AgentExecutionSettings withDecision = new AgentExecutionSettings(settings.runtimeProvider(),
                    new AgentExecutionSettings.DecisionSettings(request.getDecisionProviderId(), null,
                            AgentDecisionConfig.defaults()), settings.mode(), settings.shellTool(),
                    settings.planMaxTask(), settings.retry(), settings.compression());
            profile = new AgentRuntimeProfile(profile.agentName(), profile.mcp(), profile.mcpServers(),
                    profile.subAgent(), profile.defaultSkills(), profile.memory(), profile.planning(),
                    profile.maxToolIterations(), profile.maxTotalTokens(), withDecision);
        }

        Map<String, Object> roleSettings = request.getRoleSettings();
        Map<?, ?> plugins = roleSettings != null && roleSettings.get("plugins") instanceof Map<?, ?> p
                ? p : null;
        // 角色/会话是否显式配置了这两项能力（三态判定里「角色显式优先于平台 ON」的前提）。
        boolean roleMcpConfigured = plugins != null && plugins.get("mcp") != null;
        boolean roleSubAgentConfigured = plugins != null && plugins.get("sub_agent") != null;

        // 工具权限总闸：默认只对管理员开放。
        // 关闸时把插件集合整体清空，等价于「建 agent 但不启用任何工具」——
        // 普通账号仍能得到 agent 运行时（从而拿到自己的工作间），只是没有工具。
        // 开关本身是管理员专属配置项，普通账号看不到也改不了（见 SettingsController 的三处过滤）。
        boolean userToolAccess = isUserToolAccessAllowed();
        if (!admin && !userToolAccess) {
            plugins = null;
        }
        if (!admin && !userToolAccess && (request.getRoleSettings() != null && request.getRoleSettings().get("plugins") != null)) {
            log.info("[AiChat] 普通账号工具权限未开启，本次不启用任何工具 userId={}", AiUserContext.currentUserId());
        }

        boolean mcpOn = false;
        boolean subAgentOn = false;
        // 工具权限总闸关闸时，平台基线也不得绕过（普通账号工具权限默认关闭）。
        boolean toolsAllowed = admin || userToolAccess;
        if (toolsAllowed) {
            mcpOn = AgentRuntimeProfile.resolve(profile.mcp(), roleMcpConfigured,
                    isEnabledNode(plugins == null ? null : plugins.get("mcp")));
            subAgentOn = AgentRuntimeProfile.resolve(profile.subAgent(), roleSubAgentConfigured,
                    isEnabledNode(plugins == null ? null : plugins.get("sub_agent")));
        }

        // Plan 只读模式（Build 为默认），受当前账号工具权限总闸约束。
        boolean planOn = toolsAllowed && "plan".equalsIgnoreCase(request.getMode());

        // 会话工作间：只要有工作间就必须建 Agent —— HarnessAgent 的文件类工具以
        // workspace 为根，管理员若在"无能力"时早退，就拿不到 agent+workspace，
        // AI 只能回「我当前没有可用的文件工具来创建文件」（用户实测 2026-10-08：
        // 三个模型一致复现）。因此把 hasWorkspace 纳入早退判据。
        String agentWorkspace = resolveSessionWorkspace(request.getSessionId());
        boolean hasWorkspace = agentWorkspace != null && !agentWorkspace.isBlank();

        // MCP / 子代理 / Plan 均未开启：
        //  - 管理员且**本会话没有工作间**时保持原行为（直连，等价普通直答），避免给纯聊天凭空加一层 Agent 开销；
        //  - 普通账号、以及任何有工作间的会话仍然构建 Agent —— 他们要的正是「有自己的工作间」+ 文件工具。
        // 平台基线要求了任何 Agent 能力（MCP/子代理/默认技能/记忆体/规划/工具轮数/预算）时
        // 也不能直连，否则「配置了却不生效」。
        if (!mcpOn && !subAgentOn && !planOn && !profile.requiresAgent(toolsAllowed) && admin && !hasWorkspace) {
            log.debug("[AiChat] 管理员会话未启用任何 Agent 能力且无工作间，保持标准非 Agent 客户端 model={}",
                    request.getModel());
            return configured;
        }

        // MCP 启用时实时连接，构建私有运行时：
        //  - 会话级 serverIds 优先；其次角色 allow/deny 名单；都没有时用平台基线清单；
        //  - 三者都为空才退化为「连接全部启用服务器」（null 而非空集合——
        //    AgentMcpRuntimeService 里 null=全部启用、非空含空集合=只连所选）。
        McpSelection mcpSelection = plugins != null ? extractMcpSelection(plugins.get("mcp")) : McpSelection.none();
        java.util.Collection<String> catalogIds = null;
        java.util.Collection<String> excludeIds = null;
        if (mcpOn) {
            if (mcpSelection.only() != null) {
                catalogIds = mcpSelection.only();
            } else if (profile.mcpServers() != null) {
                catalogIds = profile.mcpServers();
            }
            excludeIds = mcpSelection.exclude();
        }
        // Agent 标识按会话稳定：初始轮与人工确认恢复轮（可能跨重启）必须落到同一
        // agent 目录 / 状态键，否则恢复时读不到待确认请求。String.hashCode 跨 JVM 稳定。
        String agentId;
        if (request.getSessionId() != null && !request.getSessionId().isBlank()) {
            agentId = "role-" + Integer.toHexString(request.getSessionId().hashCode());
        } else {
            agentId = "role-" + Integer.toHexString(System.identityHashCode(configured));
        }
        AgentDefinition selectedDefinition = configuredAgentDefinition(profile.agentName());
        String instruction = request.getSystemPrompt();
        if ((instruction == null || instruction.isBlank()) && selectedDefinition != null) {
            instruction = selectedDefinition.getInstruction();
        }
        if (instruction == null || instruction.isBlank()) {
            instruction = "You are a helpful assistant.";
        }
        // opencode 运行时禁止 leader 定义（OpencodeServerAgent#validateDefinition 对 isLeader()
        // 直接抛 UnsupportedOperationException），编排委派交给下面的 mode(AUTO)；
        // 其它运行时维持 leader(subAgentOn) 原语义。与 SysAiAgentServiceImpl#rebuildAgent 同口径。
        Agent agent = agentProviderFactory.createAgent(profile.execution().runtimeProvider());
        AgentMcpRuntimeService.McpRuntime runtime = null;
        DecisionsClient decisionsClient = null;
        AutoCloseable managedChildren = null;
        try {
        AgentMode effectiveMode = profile.execution().mode() != null ? profile.execution().mode()
                : subAgentOn ? AgentMode.AUTO : AgentMode.SINGLE;
        if (!subAgentOn && effectiveMode != AgentMode.SINGLE && effectiveMode != AgentMode.PLAN_AND_EXECUTE) {
            throw new IllegalArgumentException("使用编排模式前请开启子代理委派");
        }
        if (mcpOn && !agent.supportedFeatures().contains("mcp")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持平台 MCP 接入");
        }
        boolean opencodeRuntime = agent instanceof OpencodeServerAgent;
        AgentDefinition.Builder definitionBuilder = AgentDefinition.builder()
                .id(agentId)
                .name(profile.agentName() != null ? profile.agentName() : "Assistant")
                .description(selectedDefinition != null ? selectedDefinition.getDescription() : null)
                .role(selectedDefinition != null ? selectedDefinition.getRole() : null)
                .instruction(instruction)
                .leader(subAgentOn && !opencodeRuntime)
                .mcp(mcpOn)
                // 平台基线：记忆体与规划（opencode 自管记忆，此处只影响 agentscope/langchain4j）。
                // 规划带工具，同样受工具权限总闸约束。
                .memory(profile.memory())
                .planning(toolsAllowed && profile.planning());
        // 子代理白名单（settings.agents）：仅总开关开启时消费，选中的角色解析为可路由的子 Agent；
        // 开关关闭时不消费残留白名单（与前端「总开关关闭不写残留」口径对齐）。
        int routedSubAgents = subAgentOn ? attachRoleSubAgents(definitionBuilder, roleSettings) : 0;
        if ((request.getSystemPrompt() == null || request.getSystemPrompt().isBlank())
                && selectedManaged != null && selectedManaged.getSystemPrompt() != null
                && !selectedManaged.getSystemPrompt().isBlank()) {
            definitionBuilder.systemPrompt(selectedManaged.getSystemPrompt());
        }
        AgentDefinition definition = definitionBuilder.build();
        agent.chatClient(AgentChatClient.borrowedClient(configured))
                .definition(definition)
                // 子代理编排存在时 AUTO 路由，否则 SINGLE（主 Agent 直接调用工具）
                .mode(effectiveMode)
                .mcp(mcpOn);
        if (agent.supportedFeatures().contains("decision-risk")) {
            agent.riskAdjudicator(agentApprovalGate);
        }
        if (!opencodeRuntime) definition.getAgents().forEach(agent::subAgent);
        if (!admin && !toolsAllowed && agent.supportedFeatures().contains("native-read-only")) {
            throw new IllegalArgumentException("当前账号未开放原生 Agent 工具权限");
        }
        if (!toolsAllowed && profile.execution().decision().config().enabled()
                && profile.execution().decision().config().decisionTool()) {
            throw new IllegalArgumentException("当前账号未开放 Agent 决策工具权限");
        }
        decisionsClient = executionConfigurer.configure(agent, profile, effectiveMode);
        // 业务会话标识作为 defaultSessionId：进入 Plan / 读取 AgentState 必需，缺失会抛 NPE
        if (request.getSessionId() != null && !request.getSessionId().isBlank()) {
            agent.sessionId(request.getSessionId());
        }
        // 工作目录：以系统设置「通用设置 - 工作目录基路径」为根，每会话独立子目录，避免跨会话文件冲突
        // （复用上方已解析的 agentWorkspace：早退判据与这里必须看同一个值）
        if (agentWorkspace != null) {
            agent.workspace(agentWorkspace);
        }
        if (subAgentOn && selectedManaged != null) {
            managedChildren = managedAgentService.configureSessionSubAgents(selectedManaged.getName(), agent, agentWorkspace);
        }
        // shell 通道只留给管理员。
        // 文件工具由框架的路径白名单挡住越界（默认 ROOTED，实测 .. 与绝对路径都被拒），
        // 但 shell 是一条命令字符串，`cat /etc/passwd`、`curl` 外发这类都绕得过去——
        // 对「不准出工作间」的账号，只能把整条通道关掉，不能指望路径规则兜住。
        if (!admin) {
            agent.shellTool(false);
        }
        if (agent instanceof OpencodeServerAgent nativeAgent) {
            // SINGLE 不自动移除委派工具；双向写入，避免上一轮关闭项残留。
            nativeAgent.delegation(subAgentOn);
        }
        // 角色技能必须注册成 Agent 的技能工具：Agent 运行时以 definition 的 system prompt
        // 为准，不会继承底层 ChatClient 的 skillPrompt，只靠提示词注入等于没生效。
        // 角色/会话未选技能时回落平台基线技能（角色已选则角色优先）。
        // 总闸关闭时跳过角色和基线技能；原生运行时还要关闭自动发现的技能。
        if (toolsAllowed) {
            applySessionSkills(agent, request, profile.defaultSkills());
        } else if (agent instanceof OpencodeServerAgent nativeAgent) {
            nativeAgent.skillSelection(List.of());
        }
        // 规划能力：会话形态要求 plan，或平台基线打开了 planning，都注册 Plan 能力。
        // 会话形态进入 plan 时首轮即只读；仅基线打开时保留「可进入规划」但默认按构建执行。
        // 规划会带出 plan_write 等工具，同样受工具权限总闸约束。
        boolean baselinePlanning = toolsAllowed && profile.planning();
        if (planOn) {
            if (!agent.supportedFeatures().contains("planning")) {
                throw new IllegalArgumentException("所选 Agent 运行时不支持平台只读规划");
            }
            // 注册 Plan 能力并在首轮即进入只读，不产生文件写入/命令执行等副作用
            agent.plan(true).startInPlanMode(true);
            // 规划模式需要「只读调研若干轮 + plan_write 记录计划 + plan_exit 请求批准」，
            // 默认 5 轮会在 plan_write 当轮触发 ExceedMaxIters、把 plan_exit 挤掉。
            // 这里给规划模式独立的迭代预算（10），确保能走到 plan_exit 等待用户批准。
            agent.maxToolIterations(10);
        } else if (baselinePlanning) {
            agent.plan(true);
        }
        // 工具循环轮数基线：仅在会话形态未接管（非 plan）且配置为正数时生效，
        // 0 表示沿用运行时默认，不主动覆盖。
        if (!planOn && profile.maxToolIterations() > 0) {
            agent.maxToolIterations(profile.maxToolIterations());
        }
        // B1/B2/B4：会话预算熔断 + 评测落库。预算来源 = 会话目标 settings.goal.tokenBudget；
        // 会话未设预算时回落平台基线 agent_max_total_tokens。两者都没有则不熔断。
        // evalHook 把每次运行结果落 agent_eval_record。
        // 各运行时按自身的预算跟踪契约执行；不将配置接收等同于真实熔断验收。
        applySessionBudgetAndEval(agent, request.getSessionId(), profile.maxTotalTokens());
        runtime = agentMcpRuntimeService.configure(agent, mcpOn, catalogIds, excludeIds);
        AgentChatClient wrapper = new AgentChatClient(agent)
                .withCloseHook(runtime != null ? runtime::close : null)
                .withCloseHook(decisionsClient != null ? decisionsClient::close : null)
                .withAgentClose();
        if (managedChildren != null) {
            AutoCloseable children = managedChildren;
            wrapper.withCloseHook(() -> {
                try { children.close(); }
                catch (Exception failure) { throw new IllegalStateException("释放子 Agent 失败", failure); }
            });
        }
        // 会话待办镜像（G2）：Agent 运行时（opencode）调用 todowrite 时，工具入参
        // 经 TOOL_START 事件透出；这里按会话旁路拦截，把全量待办列表整表替换进
        // sys_ai_session_todo 并广播 todo_updated。回调异常已在 AgentChatClient 兜底，
        // 不影响对话流；无业务会话（解析不出数字主键）的轮次不挂镜像。
        Long todoSessionId = resolveMirrorableSessionId(request.getSessionId());
        if (todoSessionId != null) {
            final Long mirrorSessionId = todoSessionId;
            final String mirrorUserId = AiUserContext.currentUserId();
            wrapper.withToolObserver((toolName, toolInput) -> {
                if (AiSessionTodoService.TOOL_NAME_TODOWRITE.equals(toolName)) {
                    sessionTodoService.replaceFromAgent(mirrorSessionId, mirrorUserId, toolInput);
                }
            });
        }
        // 把本轮的中断动作登记到活跃流注册表：
        // 用户点「停止」时，ChatStreamRegistry.requestStop 会调它，
        // 真正掐断在跑的执行（opencode 子进程 / agentscope Harness / langchain4j 循环），
        // 而不是只把前端那条帧通道关掉、后台继续空转。
        if (request.getSessionId() != null && !request.getSessionId().isBlank()) {
            chatStreamRegistry.bindInterrupter(request.getSessionId(), wrapper::interrupt);
        }
        // 日志文案不能写死「管理员会话」：统一之后普通账号也走这条路径，
        // 写死会在排查时把人引到「这一定是管理员在操作」的错误结论上。
        log.info("[AiChat] 会话切换到 Agent 运行时 userId={}, admin={}, agentId={}, mode={}, mcp={}, subAgent={}, subAgents={}, plan={}",
                AiUserContext.currentUserId(), admin, agentId, effectiveMode,
                mcpOn, subAgentOn, routedSubAgents, planOn);
        return wrapper;
        } catch (RuntimeException | Error failure) {
            try {
                agent.close();
            } catch (RuntimeException | Error closeError) {
                if (failure != closeError) {
                    failure.addSuppressed(closeError);
                }
                log.warn("[AiChat] Agent 装配失败后的实例清理失败 agentId={}", agentId, closeError);
            } finally {
                if (managedChildren != null) {
                    try { managedChildren.close(); }
                    catch (Exception closeError) {
                        if (failure != closeError) failure.addSuppressed(closeError);
                    }
                }
                if (decisionsClient != null) {
                    try { decisionsClient.close(); }
                    catch (RuntimeException | Error closeError) {
                        if (failure != closeError) failure.addSuppressed(closeError);
                    }
                }
                if (runtime != null) {
                    try {
                        runtime.close();
                    } catch (RuntimeException | Error closeError) {
                        if (failure != closeError) {
                            failure.addSuppressed(closeError);
                        }
                        log.warn("[AiChat] Agent 装配失败后的 MCP 清理失败 agentId={}", agentId, closeError);
                    }
                }
            }
            throw failure;
        }
    }

    /**
     * 按管理员配置名称读取定义，不修改或复用注册表持有的运行时实例。
     *
     * <p>会话只继承名称、描述、角色与缺省指令；模型、工具、预算、回调和会话状态
     * 仍由本轮配置独立装配，避免注册对象中的管理器或历史跨会话共享。</p>
     *
     * @param name 已保存的唯一名称；null 表示沿用默认会话定义
     * @return 已注册定义；未配置时返回 null
     */
    private AgentDefinition configuredAgentDefinition(String name) {
        if (name == null) {
            return null;
        }
        Agent registered = agentRegistry.getByName(name);
        AgentDefinition definition = registered != null ? registered.getDefinition() : null;
        if (definition == null) {
            throw new IllegalArgumentException("配置的 Agent 名称未注册或缺少定义: " + name);
        }
        return definition;
    }

    /**
     * 解析可镜像待办的业务会话数字标识。
     *
     * <p>聊天请求的 {@code sessionId} 通常是 {@code sys_ai_session} 数字主键的字符串形式
     * （前端 {@code String(session.id)}）；历史别名（UUID 等）经会话映射表归一。
     * 解析不到时返回 {@code null}，本轮回退不挂待办镜像。</p>
     *
     * @param sessionId 请求携带的会话标识
     * @return 数字主键；不可解析时 {@code null}
     */
    private Long resolveMirrorableSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        if (sessionId.matches("\\d+")) {
            return Long.parseLong(sessionId);
        }
        return AiSessionController.SESSION_DIALOG_MAP.get(sessionId);
    }

    /**
     * 为本次会话 Agent 挂载预算熔断与评测落库（B1/B2/B4 装配点）。
     *
     * <p>预算来源：会话目标 {@code settings.goal.tokenBudget}（目标面板设置的令牌预算），
     * 仅约束 Token 总量，其余维度不限；会话未设时回落平台预算，均未设时不熔断。
     * 评测：把每次运行结果落 {@code agent_eval_record}（进程内单例记录器）。</p>
     *
     * <p>预算由各运行时实现的跟踪器执行，评测回调由支持该回调的实现消费。
     * 装配异常只告警，不阻断对话主流程；真实熔断与落库需另行验收。</p>
     *
     * @param agent     待装配的 Agent 实例
     * @param sessionId 会话标识（可空）
     * @param baselineTokenBudget 平台基线预算，0 表示未配置
     */
    private void applySessionBudgetAndEval(Agent agent, String sessionId, long baselineTokenBudget) {
        try {
            Long budgetTokens = sessionTokenBudget(sessionId);
            // 会话目标自带的预算优先；会话未设预算时回落平台基线 agent_max_total_tokens。
            if (budgetTokens == null && baselineTokenBudget > 0) {
                budgetTokens = baselineTokenBudget;
            }
            if (budgetTokens != null && budgetTokens > 0) {
                agent.budget(new AgentBudget(budgetTokens, 0L, 0L, 0L, 0L, 0L));
                log.info("[AiChat] 会话预算已挂载 sessionId={} maxTotalTokens={}", sessionId, budgetTokens);
            }
        } catch (Exception e) {
            log.warn("[AiChat] 会话预算解析失败，本次不设预算 sessionId={}", sessionId, e);
        }
        try {
            agent.evalHook(agentEvalRecorderProvider.recorder());
        } catch (Exception e) {
            log.warn("[AiChat] 评测记录器不可用，本次不落评测 sessionId={}", sessionId, e);
        }
    }

    /**
     * 读取会话目标的令牌预算。
     *
     * @param sessionId 会话标识
     * @return 预算值；会话无目标 / 未设预算 / 会话不可解析时 {@code null}
     */
    private Long sessionTokenBudget(String sessionId) {
        Long id = resolveMirrorableSessionId(sessionId);
        if (id == null) {
            return null;
        }
        SessionGoalService.GoalView goal = sessionGoalService.getGoal(id);
        return goal == null ? null : goal.tokenBudget();
    }

    /**
     * 将角色子代理白名单（settings.agents）解析为子 Agent 定义并挂载到主 Agent。
     *
     * <p>白名单形如 {@code {"<roleId>": true, ..., "__default": false}}，键为可被委派的
     * 角色 id；{@code generic} 是前端虚拟的「通用子代理」。仅消费显式 {@code true} 的条目；
     * 总开关（plugins.sub_agent.enabled）未开启时本方法不会被调用，残留白名单不生效。
     * 子 Agent 未单独配置模型时，运行时回落到会话主模型；角色可见性以角色列表接口为准，
     * 这里仅要求角色处于启用状态。</p>
     *
     * @param builder      主 Agent 定义构建器
     * @param roleSettings 角色完整设置（角色 settings JSON 的解析结果）
     * @return 实际挂载的子 Agent 数量
     */
    private int attachRoleSubAgents(AgentDefinition.Builder builder, Map<String, Object> roleSettings) {
        Object agentsCfg = roleSettings == null ? null : roleSettings.get("agents");
        if (!(agentsCfg instanceof Map<?, ?> agentsMap) || agentsMap.isEmpty()) {
            return 0;
        }
        List<Integer> roleIds = new ArrayList<>();
        boolean generic = false;
        for (Map.Entry<?, ?> entry : agentsMap.entrySet()) {
            if (!isEnabledNode(entry.getValue())) {
                continue;
            }
            String key = String.valueOf(entry.getKey());
            if (key.startsWith("__")) {
                continue;
            }
            if ("generic".equalsIgnoreCase(key)) {
                generic = true;
                continue;
            }
            try {
                roleIds.add(Integer.valueOf(key));
            } catch (NumberFormatException ignore) {
                log.debug("[AiChat] 子代理白名单含非角色 id，忽略 key={}", key);
            }
        }
        int attached = 0;
        if (!roleIds.isEmpty()) {
            List<SysAiRole> roles = sysAiRoleMapper.selectList(
                    new LambdaQueryWrapper<SysAiRole>().in(SysAiRole::getId, roleIds));
            for (SysAiRole role : roles) {
                if (role == null || !Integer.valueOf(1).equals(role.getStatus())) {
                    continue;
                }
                builder.subAgent(AgentDefinition.builder()
                        .id("role-sub-" + role.getId())
                        .name(role.getName())
                        .description(role.getDescription())
                        .instruction(role.getSystemPrompt() != null && !role.getSystemPrompt().isBlank()
                                ? role.getSystemPrompt() : "You are a helpful assistant.")
                        .leader(false)
                        .build());
                attached++;
            }
        }
        if (generic) {
            builder.subAgent(AgentDefinition.builder()
                    .id("generic")
                    .name("通用子代理")
                    .description("适用于通用任务的子代理，无需特定角色设定，权限继承父角色设置")
                    .instruction("你是通用子代理，负责承接无需特定角色设定的通用任务；"
                            + "严格遵循父角色的工作规范、语言与输出要求，完成后如实汇报结果。")
                    .leader(false)
                    .build());
            attached++;
        }
        return attached;
    }

    /**
     * 解析工作目录基路径：读取系统设置「通用设置 - 工作目录基路径」，确保其存在后返回。
     *
     * <p>注意：HarnessAgent 会在该基路径下再按会话标识（defaultSessionId）自动建立每会话
     * 独立的工作子目录（{@code <基路径>/<sessionId>/}），故此处<b>只返回基路径</b>，
     * 不再额外拼接 sessionId，避免出现 {@code base/<id>/<id>} 双重嵌套。</p>
     *
     * @param sessionId 业务会话标识（保留参数以便日志/扩展，当前不参与路径拼接）
     * @return 工作目录基路径绝对路径；未配置或创建失败时返回 null（回退底层默认目录）
     */
    private String resolveSessionWorkspace(String sessionId) {
        // 会话绑定了项目目录时，工作间以项目为根：harness 的 WorkspaceManager 会在其下再拼 <sessionId>，
        // 因此这里只给到项目目录，不能再补会话段（否则会出现 <项目>/<会话>/<会话>）。
        java.nio.file.Path project = sessionWorkspaceResolver.projectRoot(sessionId);
        if (project != null) {
            return project.toString();
        }
        /*
         * 账号工作目录统一委托 WorkspacePathResolver：<配置中心 workspaceBaseDir>/<账号>，
         * 空配置兜底 ~/ai-workspace。此前这里自己读配置、空配置直接返回 null，
         * harness 于是落到自己的默认目录，用户在工作区里看不到 AI 写的文件（报障②）。
         * 这里**不要**拼会话段：harness 的 WorkspaceManager 会在 workspace 下再建 <sessionId>。
         */
        try {
            return workspacePathResolver.agentWorkspace().toString();
        } catch (Exception e) {
            log.warn("[AiChat] 解析账号工作目录失败 userId={}: {}",
                    AiUserContext.currentUserId(), e.getMessage());
            return null;
        }
    }

    /**
     * 普通账号是否被允许调用工具。
     *
     * <p>读「对话路由」分组的 {@code user_tool_access}（管理员专属配置项，默认 false）。
     * 读取失败一律按 false 处理：闸门出故障时应偏向收紧，不能偏向放开。</p>
     *
     * @return true 表示普通账号可用工具
     */
    private boolean isUserToolAccessAllowed() {
        try {
            String value = globalSettingService
                    .getValue("runtime", "user_tool_access")
                    .orElse(null);
            return Boolean.parseBoolean(String.valueOf(value).trim());
        } catch (Exception e) {
            log.warn("[AiChat] 读取 user_tool_access 失败，按关闭处理: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 判断插件节点是否启用：布尔节点直接取值；对象节点读取 enabled（缺省 false）。
     *
     * @param node 插件节点（Boolean 或 Map）
     * @return 是否启用
     */
    private static boolean isEnabledNode(Object node) {
        if (node instanceof Boolean b) {
            return b;
        }
        if (node instanceof Map<?, ?> m) {
            Object enabled = m.get("enabled");
            return enabled != null && Boolean.parseBoolean(String.valueOf(enabled));
        }
        return false;
    }

    /**
     * 角色 MCP 选择结果。
     *
     * <p>{@code only} 非 null 表示白名单（只连这些服务器）；{@code exclude} 非 null 表示
     * 黑名单（在「全部启用」基础上排除这些服务器）。二者互斥，最多一个非 null。</p>
     *
     * @param only    白名单服务器ID；null 表示不限定
     * @param exclude 黑名单服务器ID；null 表示不排除
     */
    private record McpSelection(java.util.Collection<String> only, java.util.Collection<String> exclude) {
        /**
         * 返回「不限定」选择（白名单黑名单均为 null）。
         *
         * @return 不限定选择
         */
        static McpSelection none() {
            return new McpSelection(null, null);
        }
    }

    /**
     * 解析角色 MCP 节点的服务器选择。
     *
     * <p>口径与角色配置面板一致：会话级 {@code serverIds} 优先；否则读角色写入的
     * {@code toolkits_filter=allow|deny} + {@code toolkits_allow|toolkits_deny}
     * （ID 带 {@code mcp_} 前缀，读取时剥掉）。都不满足时返回「不限定」，即连接全部启用服务器。</p>
     *
     * @param node MCP 插件节点
     * @return MCP 选择
     */
    private static McpSelection extractMcpSelection(Object node) {
        if (!(node instanceof Map<?, ?> m)) {
            return McpSelection.none();
        }
        // 会话级显式选择优先于角色默认
        java.util.Collection<String> sessionIds = toIdSet(m.get("serverIds"), null);
        if (CollectionUtils.isNotEmpty(sessionIds)) {
            return new McpSelection(sessionIds, null);
        }
        String filter = m.get("toolkits_filter") != null
                ? String.valueOf(m.get("toolkits_filter")).trim().toLowerCase() : "";
        if ("allow".equals(filter)) {
            java.util.Collection<String> allow = toIdSet(m.get("toolkits_allow"), "mcp_");
            // 白名单模式：列表为空即「一个都不连」，绝不能退回「连全部」
            return new McpSelection(allow != null ? allow : java.util.List.of(), null);
        }
        if ("deny".equals(filter)) {
            java.util.Collection<String> deny = toIdSet(m.get("toolkits_deny"), "mcp_");
            if (CollectionUtils.isNotEmpty(deny)) {
                return new McpSelection(null, deny);
            }
        }
        return McpSelection.none();
    }

    /**
     * 把 JSON 数组节点转成字符串ID集合。
     *
     * @param node        JSON 节点
     * @param stripPrefix 需要剥离的前缀（可为 null）
     * @return ID 集合；节点不是数组时返回 null
     */
    private static java.util.Collection<String> toIdSet(Object node, String stripPrefix) {
        if (!(node instanceof List<?> list)) {
            return null;
        }
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        for (Object o : list) {
            if (o == null) {
                continue;
            }
            String v = String.valueOf(o).trim();
            if (StringUtils.isNotEmpty(stripPrefix) && v.startsWith(stripPrefix)) {
                v = v.substring(stripPrefix.length());
            }
            if (!v.isEmpty()) {
                ids.add(v);
            }
        }
        return ids;
    }

    /**
     * 把角色启用/会话选中的技能注册到 Agent 上，成为可被大模型调用的技能工具。
     *
     * <p>技能正文来自 {@link ChatSkillSupport#skills()}（磁盘 builtin/user 目录，受全局
     * 禁用名单约束）。{@code request.getSkillNames()} 已由编排器合并了即时选择与角色默认技能；
     * 它为空时回落配置中心「Agent 配置」的基线技能清单。</p>
     *
     * @param agent         目标 Agent 实例
     * @param request       对话请求（携带 skillNames）
     * @param baselineSkills 平台基线技能名清单（可为空）
     */
    private void applySessionSkills(Agent agent, AiChatRequest request, List<String> baselineSkills) {
        List<String> names = request.getSkillNames();
        // null 才回落基线；显式空数组表示本轮不选技能，不能反向补入默认技能。
        if (names == null) {
            Map<String, Object> role = request.getRoleSettings();
            if (role != null && role.get("defaultSkillNames") instanceof List<?> defaults) {
                names = defaults.stream().filter(String.class::isInstance).map(String.class::cast).toList();
            } else {
                names = baselineSkills;
            }
        }
        names = names == null ? List.of() : names.stream().filter(java.util.Objects::nonNull)
                .map(String::trim).filter(name -> !name.isEmpty()).distinct().toList();
        if (!agent.supportedFeatures().contains("skills")) {
            if (!names.isEmpty()) throw new IllegalArgumentException("所选 Agent 运行时不支持平台技能");
            return;
        }
        chatSkillSupport.configureAgent(agent, names);
    }

    /**
     * 提取用户本次输入文本。
     *
     * @param request 对话请求
     * @return 用户输入（可为空字符串）
     */
    private static String promptOf(AiChatRequest request) {
        return request.getPrompt() != null ? request.getPrompt() : "";
    }

    /**
     * 记录同步对话用量（从响应提取用量）。
     *
     * @param client   客户端
     * @param callType 调用类型
     * @param response 同步响应
     * @param userId   归属用户标识
     * @param appKey   appKey（可为空）
     */
    private void recordUsage(ChatClient client, String callType, ChatSyncResponse response, String userId, String appKey) {
        recordUsage(client, callType, response != null ? response.getUsage() : null, userId, appKey);
    }

    /**
     * 记录同步对话用量。
     *
     * @param client   客户端
     * @param callType 调用类型
     * @param usage    用量
     * @param userId   归属用户标识
     * @param appKey   appKey（可为空）
     */
    private void recordUsage(ChatClient client, String callType, com.chua.common.support.ai.AiUsage usage, String userId, String appKey) {
        if (usage == null) {
            return;
        }
        try {
            usageRecorderInterceptor.record(
                    "chat",
                    usage.getProvider(),
                    usage.getModel() != null ? usage.getModel() : client.getModel(),
                    callType,
                    usage,
                    UUID.randomUUID().toString(),
                    userId
            );
        } catch (Exception e) {
            log.warn("[UsageRecorder] 记录失败: {}", e.getMessage());
        }
        accumulateAppKeyTokens(appKey, usage);
    }

    /**
     * 记录流式对话用量。
     *
     * @param usage    用量
     * @param userId   请求线程捕获的归属用户标识
     * @param source   用量来源（可为空）
     * @param appKey   appKey（可为空）
     */
    private void recordStreamUsage(com.chua.common.support.ai.AiUsage usage, String userId, String source, String appKey) {
        recordUsage(usage, "chat_stream", userId, source, appKey);
    }

    /**
     * 记录用量（无 appKey 归属）：控制台直连等未携带 Key 的调用走这里。
     *
     * <p>没有 Key 就不结算台账，只写用量明细 —— 这是「一笔调用只有一个归属」的边界。</p>
     *
     * @param usage    用量
     * @param callType 调用类型
     * @param userId   归属用户标识
     */
    private void recordUsage(com.chua.common.support.ai.AiUsage usage, String callType, String userId) {
        recordUsage(usage, callType, userId, null, null);
    }

    /**
     * 记录用量，并显式标注用量来源。
     *
     * @param usage    用量
     * @param callType 调用类型
     * @param userId   归属用户标识
     * @param source   用量来源 service/third_party/self，为空按默认口径
     * @param appKey   appKey（可为空）
     */
    private void recordUsage(com.chua.common.support.ai.AiUsage usage, String callType, String userId, String source, String appKey) {
        if (usage == null) {
            return;
        }
        try {
            usageRecorderInterceptor.record(
                    "chat",
                    usage.getProvider(),
                    usage.getModel(),
                    callType,
                    usage,
                    UUID.randomUUID().toString(),
                    userId,
                    source
            );
        } catch (Exception e) {
            log.warn("[UsageRecorder] 记录失败: {}", e.getMessage());
        }
        accumulateAppKeyTokens(appKey, usage);
    }

    /**
     * 把本次调用的 Token 累计到 appKey 台账（「按 Token 总量」配额的唯一写入口）。
     *
     * <p>为什么必须在这里累计：网关侧 {@code _appKey} 过去只被<b>写入</b>请求参数，全仓库
     * 没有任何读取方 —— 于是「按 Token 总量」这把配额在网关上从来不会增长，用户把额度用光
     * 也不会被拦，只有服务实例端口自己 {@code consumeQuota} 时才涨。同一把 Key 走两个入口
     * 得到两种用量，这正是「明明超了还能用」的来源。</p>
     *
     * <p>累计失败只记日志、不影响本轮回复：答案已经生成，账可以补，回复不能重来。</p>
     *
     * @param appKey 本次调用所属 appKey，可为 空（控制台直连、未带 Key 的调用）
     * @param usage  用量，可为 空
     */
    private void accumulateAppKeyTokens(String appKey, com.chua.common.support.ai.AiUsage usage) {
        if (appKey == null || appKey.isBlank() || usage == null) {
            return;
        }
        try {
            // totalTokens 缺失时退回 input+output：部分 SPI 客户端只填分项
            long tokens = 0L;
            if (usage.getTotalTokens() != null) {
                tokens = usage.getTotalTokens();
            } else {
                if (usage.getInputTokens() != null) {
                    tokens += usage.getInputTokens();
                }
                if (usage.getOutputTokens() != null) {
                    tokens += usage.getOutputTokens();
                }
            }
            if (tokens <= 0L) {
                return;
            }
            sysAiAppKeyService.updateTokenQuotaByAppKey(appKey, tokens);
        } catch (Exception e) {
            log.warn("[AppKey] Token 配额累计失败 appKey={} tokens={}: {}",
                    appKey, usage.getTotalTokens(), e.getMessage());
        }
    }

    /**
     * 触发错误回调，回调自身异常不外抛。
     *
     * @param onError 错误回调，可为 null
     * @param error   错误
     */
    private static void notifyError(Consumer<Throwable> onError, Throwable error) {
        if (onError == null) {
            return;
        }
        try {
            onError.accept(error);
        } catch (Exception e) {
            log.debug("[ai] 错误回调执行失败，已忽略: {}", e.getMessage());
        }
    }

    /**
     * 写一行入站访问日志（路由拓扑页「入站流量」的唯一写入口）。
     *
     * <p>为什么放在门面而不是控制器：网关 {@code /v2/v1/chat/completions}、控制台会话、
     * 服务实例三条链路最终都收敛到 {@link #callForResult} 与 {@link #streamWithUsage}，
     * 在这里写才不会出现「网关请求在拓扑页上看不见」。此前只有服务实例的裸
     * HttpExchange 在写这张表，路由页左列显示的是别人的流量。</p>
     *
     * <p>{@code router_group} 取模型复合标识 {@code 供应商ID:模型名} 的前缀：
     * 路由组对外就是这个名字，前缀即组。非路由组的直连调用前缀只是普通供应商 ID，
     * 拓扑页按组过滤时自然不会被算进任何一个组。</p>
     *
     * <p>失败只记日志：拓扑是观测视图，不能因为写日志失败把已经生成的回复丢掉。</p>
     *
     * @param request  对话请求
     * @param appKey   本次调用所属 AppKey，可为空（控制台直连）
     * @param userId   归属用户标识，可为空
     * @param status   终态状态码（成功 200 / 上游失败 502 / 无可用客户端 400）
     * @param usage    用量，可为空（失败时通常没有用量）
     * @param latencyMs 处理耗时（毫秒）
     */
    private void recordAccessLog(AiChatRequest request, String appKey, String userId, int status,
                                 com.chua.common.support.ai.AiUsage usage, long latencyMs) {
        if (appKey == null || appKey.isBlank()) {
            // 无 AppKey 的调用（控制台直连 / 本地信任模式）进不了拓扑页的入站列：
            // 聚合口径 INNER JOIN AppKey 台账，写进来也只是给日志表添噪声与写压力
            return;
        }
        try {
            SysAiServiceAccessLog row = new SysAiServiceAccessLog();
            String model = request == null ? null : request.getModel();
            row.setModel(model);
            row.setEndpoint("/v2/v1/chat/completions");
            row.setMethod("POST");
            row.setProtocol("openai");
            row.setRouterGroup(routerGroupOf(model));
            row.setStatus(status);
            int p = usage != null && usage.getInputTokens() != null ? usage.getInputTokens() : 0;
            int c = usage != null && usage.getOutputTokens() != null ? usage.getOutputTokens() : 0;
            row.setPromptTokens(p);
            row.setCompletionTokens(c);
            row.setTotalTokens(usage != null && usage.getTotalTokens() != null ? usage.getTotalTokens() : p + c);
            row.setLatencyMs(Math.max(latencyMs, 0L));
            row.setAppKey(appKey);
            row.setUserId(userId);
            accessLogMapper.insert(row);
        } catch (Exception e) {
            log.warn("[AccessLog] 入站流量记录失败 model={} appKey={}: {}",
                    request == null ? null : request.getModel(), appKey, e.getMessage());
        }
    }

    /**
     * 从复合模型标识里取路由组前缀。
     *
     * @param model 模型标识（{@code 供应商ID:模型名}），可为空
     * @return 前缀；没有复合结构时返回 {@code null}
     */
    private static String routerGroupOf(String model) {
        if (model == null || model.isBlank()) {
            return null;
        }
        int idx = model.indexOf(':');
        if (idx <= 0 || idx == model.length() - 1) {
            return null;
        }
        return model.substring(0, idx).trim();
    }

    /**
     * 取本次调用所属 appKey（网关在请求参数里注入 {@code _appKey}）。
     *
     * @param request 对话请求，可为 空
     * @return appKey；未携带时返回 null
     */
    private static String appKeyOf(AiChatRequest request) {
        if (request == null || request.getParameters() == null) {
            return null;
        }
        Object v = request.getParameters().get("_appKey");
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    /**
     * 应用分组默认角色：把分组的默认角色按当前形态解析成系统提示词写进请求。
     *
     * <p>只在「调用方没给提示词」时生效：显式 {@code systemPrompt} 或消息里自带的
     * {@code system} 消息都算调用方已指定，分组默认值不覆盖它们（默认值的语义就是
     * 「没指定时用我」）。分组与 Key 的归属真源仍是
     * {@code sys_ai_app_key.sys_ai_app_key_group_id}。</p>
     *
     * @param request 对话请求，可为 null
     */
    private void applyGroupDefaultRole(AiChatRequest request) {
        if (request == null) {
            return;
        }
        String explicit = request.getSystemPrompt();
        if (explicit != null && !explicit.isBlank()) {
            return;
        }
        if (hasSystemMessage(request.getMessages())) {
            return;
        }
        Integer groupId = resolveGroupId(request);
        if (groupId == null) {
            return;
        }
        try {
            String prompt = sysAiGroupRoleResolver.systemPrompt(groupId, request.getMode());
            if (prompt != null && !prompt.isBlank()) {
                request.setSystemPrompt(prompt);
                log.info("[AiChat] 命中分组默认角色提示词 groupId={} mode={} 长度={}",
                        groupId, request.getMode(), prompt.length());
            }
        } catch (Exception e) {
            log.warn("[AiChat] 应用分组默认角色失败 groupId={}: {}", groupId, e.getMessage());
        }
    }

    /**
     * 判断消息列表里是否已有 {@code system} 角色消息。
     *
     * @param messages 消息列表，可为 null
     * @return 存在 system 消息时返回 true
     */
    private static boolean hasSystemMessage(List<Map<String, Object>> messages) {
        if (CollectionUtils.isEmpty(messages)) {
            return false;
        }
        for (Map<String, Object> msg : messages) {
            if (msg != null && "system".equals(String.valueOf(msg.get("role")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取本次调用所属分组主键。
     *
     * <p>优先级：请求参数 {@code _groupId}（网关按 Key 解析后显式下发）→
     * {@code _appKey} 反查 Key 的分组。两者都没有时返回 null（不受分组约束）。</p>
     *
     * @param request 对话请求，可为 null
     * @return 分组主键；无法确定时返回 null
     */
    private Integer resolveGroupId(AiChatRequest request) {
        if (request == null || request.getParameters() == null) {
            return null;
        }
        Object raw = request.getParameters().get("_groupId");
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw != null && !String.valueOf(raw).isBlank()) {
            try {
                return Integer.valueOf(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
                log.debug("[AiChat] _groupId 非数字，按 Key 反查: {}", raw);
            }
        }
        String appKey = appKeyOf(request);
        if (appKey == null) {
            return null;
        }
        try {
            return sysAiAppKeyService.getGroupIdByAppKey(appKey);
        } catch (Exception e) {
            log.warn("[AiChat] 按 appKey 反查分组失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 回填调用时延（总耗时 / 首字时延）到 {@link com.chua.common.support.ai.AiUsage}，
     * 使持久化的 sys_AI_usage 携带 第一个_令牌_延迟 / total_延迟。
     *
     * @param usage       待回填的用量（可为 空）
     * @param start       调用开始时间戳（ms）
     * @param end         调用结束时间戳（ms）
     * @param firstTokenAt 首个内容 chunk 到达时间戳（ms）；0 表示未知（同步调用）
     */
    private void enrichLatency(com.chua.common.support.ai.AiUsage usage, long start, long end, long firstTokenAt) {
        if (usage == null) {
            return;
        }
        long duration = Math.max(0L, end - start);
        usage.setDurationMillis(duration);
        if (firstTokenAt > 0) {
            usage.setFirstTokenLatencyMillis(Math.max(0L, firstTokenAt - start));
        } else if (usage.getFirstTokenLatencyMillis() == null) {
 // 非流式（同步）无独立首字时刻：以整体耗时近似，避免统计被 空 拉低
            usage.setFirstTokenLatencyMillis(duration);
        }
    }

    /**
     * 获取（带缓存的）DB 提供者 对话客户端。
     *
     * @param provider DB 提供者
     * @param model    模型名称
     * @return 底层 对话客户端，构建失败返回 空
     */
    private ChatClient getCachedDbClient(SysAccountChannel provider, String model) {
        String cacheKey = provider.getProviderId() + "::" + model;
        long now = System.currentTimeMillis();
        CachedDbClient cached = dbClientCache.get(cacheKey);
        if (cached != null && now - cached.builtAt() < DB_CLIENT_CACHE_TTL_MILLIS) {
            return cached.client();
        }
        ChatClient built = buildProviderChatClient(provider, model);
        if (built != null) {
            dbClientCache.put(cacheKey, new CachedDbClient(built, now));
        }
        return built;
    }

    /**
     * 读取 extra 中的字符串值。
     *
     * @param extra 扩展配置
     * @param key   键名
     * @return 字符串值；缺失返回 null
     */
    private static String extraString(Map<String, Object> extra, String key) {
        if (extra == null) {
            return null;
        }
        Object value = extra.get(key);
        return value == null ? null : value.toString();
    }
}
