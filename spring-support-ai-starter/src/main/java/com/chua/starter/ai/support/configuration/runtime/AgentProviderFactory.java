package com.chua.starter.ai.support.configuration.runtime;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentRouter;
import com.chua.common.support.ai.agent.CapabilityAgentRouter;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.deeplearning.support.agent.opencode.OpencodeServerProcess;
import com.chua.deeplearning.support.engine.CliModelRunner;
import com.chua.starter.ai.capability.setting.GlobalSettingReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import com.chua.starter.ai.capability.setting.provider.RuntimeGlobalSettingProvider;

/**
 * Agent 引擎工厂：按管理员「对话路由 - Agent 引擎实现」配置创建 Agent。
 *
 * <p>默认使用 {@value #DEFAULT_PROVIDER}；所选引擎
 * 不可用时自动降级到 {@value #FALLBACK_PROVIDER}，并把降级原因写进日志与
 * {@link #resolution()}，供设置接口与管理台展示。</p>
 *
 * <p>工厂只检查或准备可执行文件；原生服务在业务后端注入状态存储后由各 Agent
 * 按需启动。读取配置与准备运行时不创建全局服务、会话目录或原生会话数据。</p>
 *
 * <p>opencode 引擎由每个运行时自己的 {@code opencode serve} + HTTP 会话承载
 * （SPI 名 {@value #OPENCODE_SERVER_PROVIDER}），不再实例化基于 {@code opencode run}
 * 子进程的旧实现；旧配置值 {@code opencode} 作为兼容别名归一到这里。</p>
 *
 * @since 4.0.0.48
 * @author CH
 */
@Slf4j
@Component
public class AgentProviderFactory {

    /**
     * 默认 Agent 实现。
     */
    public static final String DEFAULT_PROVIDER = RuntimeGlobalSettingProvider.DEFAULT_AGENT_IMPL;

    /**
     * 基于 opencode 独立本地服务的 Agent 实现（HTTP + SSE）。
     */
    public static final String OPENCODE_SERVER_PROVIDER = "opencode-server";

    /**
     * opencode 不可用时的降级实现。
     */
    public static final String FALLBACK_PROVIDER = "agentscope";

    /**
     * 历史引擎名到实际运行时 SPI 的映射。
     *
     * <p>{@code opencode} 早期指向 {@code opencode run} CLI 子进程实现：该实现是自治叶子
     * 执行器，无法复用 MCP / 技能 / 记忆 / 规划等工具链。自本版本起，opencode 能力统一由
     * {@code opencode serve} + HTTP 会话提供，因此把历史配置值与界面旧值都
     * 归一为 {@value #OPENCODE_SERVER_PROVIDER}，避免同一引擎出现两套能力口径。</p>
     */
    private static final Map<String, String> LEGACY_PROVIDER_ALIASES =
            Map.of("opencode", OPENCODE_SERVER_PROVIDER);

    /**
     * 全局设置服务
     */
    private final GlobalSettingReader globalSettingService;

    /**
     * 是否已有后台线程在准备可执行文件，避免并发重复下载。
     */
    private final AtomicBoolean preparingAsync = new AtomicBoolean(false);

    /** 最近一次运行时安装失败原因，成功准备后清除。 */
    private volatile String preparationError;

    /** 自动准备失败后的冷却时间，避免读取配置反复触发下载。 */
    private static final long PREPARATION_COOLDOWN_MILLIS = 60_000L;

    /** 最近一次准备失败的时间，手动准备可立即重试。 */
    private volatile long preparationFailedAt;

    /**
     * 能力路由：只读选择，不创建实例、不启动运行时。
     */
    private final AgentRouter capabilityRouter = new CapabilityAgentRouter();

    /**
     * 能力目录缓存时长：目录构建要实例化全部实现，按会话重算会拖慢聊天启动。
     */
    private static final long CAPABILITY_CACHE_MILLIS = 30_000L;

    /**
     * 能力目录缓存锁。
     */
    private final Object capabilityCacheLock = new Object();

    /**
     * 最近一次能力目录快照。
     */
    private volatile List<AgentRouter.Candidate> capabilityCache;

    /**
     * 能力目录快照的构建时刻（毫秒）。
     */
    private volatile long capabilityCacheAt;

    /**
     * 构造 Agent 提供商工厂。
     *
     * @param globalSettingService 全局设置服务
     */
    public AgentProviderFactory(GlobalSettingReader globalSettingService) {
        this.globalSettingService = globalSettingService;
    }

    /**
     * 创建当前配置的 Agent 实例（必要时降级）。
     *
     * @return Agent 实例
     */
    public Agent createAgent() {
        RuntimeResolution resolution = resolution();
        if (resolution.degraded()) {
            log.warn("[AgentProviderFactory] {} 不可用，已降级为 {}：{}",
                    resolution.requested(), resolution.effective(), resolution.reason());
        }
        return createAvailable(resolution.effective());
    }

    /**
     * 创建某条 Agent 独立选择的实现；显式选择不可用时拒绝，避免偷偷换引擎。
     * @param provider SPI 名；空值继承平台选择
     * @return 新实例
     */
    public Agent createAgent(String provider) {
        if (provider == null || provider.isBlank()) {
            return createAgent();
        }
        return createAvailable(effectiveRuntime(provider));
    }

    /**
     * 按必需能力创建运行时，必要时切换实现。
     *
     * <p>{@code preferred} 是管理员或角色显式选择的实现：能力不满足且
     * {@code allowFallback=false} 时直接拒绝，避免所选引擎被悄悄替换。自动模式
     * （{@code preferred} 为空）以平台当前生效实现为首选，若它缺少必需能力，再选择
     * 第一个可用的兼容实现。</p>
     *
     * <p>能力目录按 30 秒缓存（构建需要实例化全部实现，实测约 360ms）：安装或卸载
     * 实现最多 30 秒内生效，换取会话创建路径不再重复付构建成本。</p>
     *
     * @param preferred     显式运行时 SPI；空值表示继承平台配置
     * @param required      必需能力；空集合等同不限制
     * @param allowFallback 显式选择缺少能力时是否允许换实现
     * @return 新建且可用的 Agent 实例
     * @throws IllegalArgumentException 没有实现覆盖全部必需能力时
     */
    public Agent createAgent(String preferred, Set<String> required, boolean allowFallback) {
        Set<String> needed = required == null ? Set.of() : Set.copyOf(required);
        boolean automatic = preferred == null || preferred.isBlank();
        String anchor = automatic ? resolution().effective()
                : runtimeProvider(preferred.trim().toLowerCase(Locale.ROOT));
        String selected = capabilityRouter.select(anchor, needed, capabilityCandidates(),
                automatic || allowFallback);
        if (selected == null) {
            throw new IllegalArgumentException("Agent 运行时 " + anchor + " 不满足所需能力 "
                    + String.join(",", needed.stream().sorted().toList())
                    + (automatic || allowFallback ? "，且没有其它可用实现" : "，且不允许切换实现"));
        }
        return createAvailable(effectiveRuntime(selected));
    }

    /**
     * 取能力目录快照，30 秒内复用。
     *
     * <p>会话创建路径每次都会问一次能力，而目录构建需要实例化全部实现；缓存把这份
     * 成本摊到每 30 秒一次，安装/卸载实现最多延迟 30 秒生效。</p>
     *
     * @return 候选列表
     */
    private List<AgentRouter.Candidate> capabilityCandidates() {
        List<AgentRouter.Candidate> cached = capabilityCache;
        if (cached != null && System.currentTimeMillis() - capabilityCacheAt < CAPABILITY_CACHE_MILLIS) {
            return cached;
        }
        synchronized (capabilityCacheLock) {
            if (capabilityCache != null
                    && System.currentTimeMillis() - capabilityCacheAt < CAPABILITY_CACHE_MILLIS) {
                return capabilityCache;
            }
            List<AgentRouter.Candidate> fresh = buildCapabilityCandidates();
            capabilityCacheAt = System.currentTimeMillis();
            capabilityCache = fresh;
            return fresh;
        }
    }

    /**
     * 把当前 SPI 目录投影成路由候选，顺序沿用 {@link #providers()}。
     *
     * @return 候选列表
     */
    private List<AgentRouter.Candidate> buildCapabilityCandidates() {
        List<AgentRouter.Candidate> candidates = new ArrayList<>();
        for (Map<String, Object> row : providers()) {
            Object id = row.get("id");
            if (id == null) {
                continue;
            }
            Set<String> features = new LinkedHashSet<>();
            if (row.get("features") instanceof Collection<?> values) {
                for (Object value : values) {
                    if (value != null) {
                        features.add(String.valueOf(value));
                    }
                }
            }
            candidates.add(new AgentRouter.Candidate(String.valueOf(id),
                    Boolean.TRUE.equals(row.get("available")), features));
        }
        return candidates;
    }

    /**
     * 从当前 SPI 视图构建运行时目录，不启动 CLI 或本地服务。
     * @return 实现身份、实际能力和本机可用性
     */
    public List<Map<String, Object>> providers() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (String extension : ServiceProvider.of(Agent.class).getExtensions().stream().sorted().toList()) {
            String provider = extension.toLowerCase(Locale.ROOT);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", provider);
            row.put("name", provider);
            Agent agent = null;
            try {
                agent = Agent.create(provider);
                if (agent == null) {
                    continue;
                }
                row.put("available", agent.available());
                row.put("features", agent.supportedFeatures().stream().sorted().toList());
                row.put("reason", agent.unavailableReason());
            } catch (Exception | LinkageError failure) {
                row.put("available", false);
                row.put("features", List.of());
                row.put("reason", "运行时初始化不可用: " + failure.getClass().getSimpleName());
            } finally {
                if (agent != null) {
                    try { agent.close(); }
                    catch (Exception failure) { log.debug("[AgentProviderFactory] 关闭目录探测实例失败: {}", provider); }
                }
            }
            result.add(row);
        }
        return result;
    }

    /** @param provider 已归一化 SPI @return 可用的新实例 */
    private Agent createAvailable(String provider) {
        Agent agent = Agent.create(provider);
        if (agent == null) {
            throw new IllegalArgumentException("Agent 运行时未安装: " + provider);
        }
        if (!agent.available()) {
            String reason = agent.unavailableReason();
            agent.close();
            throw new IllegalArgumentException("Agent 运行时不可用: " + provider + (reason == null ? "" : "，" + reason));
        }
        return agent;
    }

    /**
     * 计算当前「界面选择 → 实际生效运行时」的完整解析结果。
     *
     * <p>这是设置接口 {@code __runtime} 与管理台状态展示的唯一数据来源：
     * 所报的生效运行时与真正实例化的运行时始终一致。</p>
     *
     * @return 解析结果
     */
    public RuntimeResolution resolution() {
        String selected = configuredProvider();
        String requested = effectiveRuntime(selected);
        if (!OPENCODE_SERVER_PROVIDER.equals(requested)) {
            // 非 opencode 引擎完全不需要探测本机 CLI / 常驻服务：多探一次就是多读一次文件系统，
            // 而且会把「opencode 装没装」这种与当前选择无关的信息混进状态块。
            return new RuntimeResolution(selected, requested, requested,
                    false, null, null, null, false);
        }
        OpencodeServerProcess.Availability availability = installationAvailability();
        if (availability.installed()) {
            return new RuntimeResolution(selected, requested, requested,
                    false, null, null, availability, preparingAsync.get());
        }
        boolean autoInstall = autoInstallEnabled();
        if (autoInstall && (preparationFailedAt == 0L
                || System.currentTimeMillis() - preparationFailedAt >= PREPARATION_COOLDOWN_MILLIS)) {
            prepareAsync();
        }
        String reason = availability.reason();
        if (reason == null || reason.isBlank()) {
            reason = "opencode 未安装（正在准备运行时）";
        }
        if (!autoInstall && !availability.installed()) {
            reason = "opencode 未安装，且已关闭自动下载";
        }
        return new RuntimeResolution(selected, requested, FALLBACK_PROVIDER,
                true, FALLBACK_PROVIDER, reason, availability, preparingAsync.get());
    }

    /**
     * 只查询可执行文件，不读取或创建原生服务状态。
     *
     * @return 安装及准备状态；各会话服务在取得业务存储后自行启动
     */
    private OpencodeServerProcess.Availability installationAvailability() {
        var binary = OpencodeServerProcess.getInstance().probeBinary();
        return new OpencodeServerProcess.Availability(binary != null,
                binary == null ? null : binary.toString(), false,
                preparingAsync.get(), binary == null, preparationError, null);
    }

    /**
     * 已配置的引擎值（未归一化，可能是历史值）。
     *
     * @return 配置值；未配置返回 {@code null}
     */
    public String configuredProvider() {
        return globalSettingService.getStr(RuntimeGlobalSettingProvider.GROUP, RuntimeGlobalSettingProvider.FIELD_AGENT_IMPL);
    }

    /**
     * 当前配置真正生效的运行时 SPI（含降级）。
     *
     * @return 实际运行时 SPI 名称
     */
    public String resolveProvider() {
        return resolution().effective();
    }

    /**
     * 是否允许自动准备 opencode 可执行文件（默认允许）。
     *
     * @return true 表示允许
     */
    public boolean autoInstallEnabled() {
        return globalSettingService.getBool(RuntimeGlobalSettingProvider.GROUP,
                RuntimeGlobalSettingProvider.FIELD_OPENCODE_AUTO_INSTALL, true);
    }

    /**
     * 后台准备可执行文件，原生服务留待业务 Agent 启动。
     *
     * @return true 表示本次真正发起了后台准备
     */
    public boolean prepareAsync() {
        if (!preparingAsync.compareAndSet(false, true)) {
            return false;
        }
        Thread.ofVirtual().name("opencode-prepare").start(() -> {
            try {
                var binary = autoInstallEnabled()
                        ? CliModelRunner.locate(CliModelRunner.opencode())
                        : CliModelRunner.probe(CliModelRunner.opencode());
                if (binary == null) {
                    preparationError = "opencode 可执行文件尚未准备完成";
                    preparationFailedAt = System.currentTimeMillis();
                    log.warn("[AgentProviderFactory] opencode 未安装，会话继续降级为 {}", FALLBACK_PROVIDER);
                } else {
                    preparationError = null;
                    preparationFailedAt = 0L;
                    log.info("[AgentProviderFactory] opencode 可执行文件已准备完成");
                }
            } catch (Exception e) {
                preparationError = "opencode 运行时准备失败";
                preparationFailedAt = System.currentTimeMillis();
                log.warn("[AgentProviderFactory] opencode 自动准备失败，会话将降级为 {}：{}",
                        FALLBACK_PROVIDER, e.getMessage());
            } finally {
                preparingAsync.set(false);
            }
        });
        return true;
    }

    /**
     * 启动期预热：配置指向 opencode 且允许自动下载时，提前在后台准备，别等第一条会话才开始拉。
     *
     * <p>只在配置里确实存在 {@code agent_impl} 记录时预热：设置表尚未初始化（例如单元测试、
     * 首次启动的极早期）时不做任何联网动作。</p>
     */
    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void warmUpOpencode() {
        if (configuredProvider() == null) {
            return;
        }
        if (!OPENCODE_SERVER_PROVIDER.equals(effectiveRuntime(configuredProvider()))) {
            return;
        }
        if (!autoInstallEnabled()) {
            return;
        }
        prepareAsync();
    }

    /**
     * 把历史引擎名映射为实际要实例化的运行时 SPI。
     *
     * @param selectedProvider 界面或接口给出的引擎选择值（已归一化的小写值）
     * @return 实际运行时 SPI 名称
     */
    public static String runtimeProvider(String selectedProvider) {
        if (selectedProvider == null) {
            return null;
        }
        return LEGACY_PROVIDER_ALIASES.getOrDefault(selectedProvider, selectedProvider);
    }

    /**
     * 计算某个「界面/接口选择值」配置的运行时 SPI。
     *
     * <p>这是唯一的归一化入口：空值使用默认，显式值按已安装 SPI 校验，再把历史引擎名
     * 映射到实际 SPI。注意它只做「配置归一」，不含可用性降级——是否真的能实例化由
     * {@link #resolution()} 判断。</p>
     *
     * @param selectedProvider 界面或接口给出的引擎选择值
     * @return 归一化后的运行时 SPI 名称
     */
    public static String effectiveRuntime(String selectedProvider) {
        if (selectedProvider == null || selectedProvider.isBlank()) {
            return DEFAULT_PROVIDER;
        }
        String runtime = runtimeProvider(selectedProvider.trim().toLowerCase(Locale.ROOT));
        boolean installed = ServiceProvider.of(Agent.class).getExtensions().stream()
                .anyMatch(extension -> extension.equalsIgnoreCase(runtime));
        if (!installed) {
            throw new IllegalArgumentException("Agent 运行时未安装: " + runtime);
        }
        return runtime;
    }

    /**
     * 引擎解析结果。
     *
     * @param selected     配置里读到的原始值（可能是历史别名）
     * @param requested    归一化后的目标运行时 SPI
     * @param effective    实际实例化的运行时 SPI（不可用时为降级实现）
     * @param degraded     是否发生降级
     * @param fallback     降级到的实现；未降级为 {@code null}
     * @param reason       降级原因；未降级为 {@code null}
     * @param opencode     opencode 运行时可用性快照
     * @param preparing    是否有后台准备任务在执行
     */
    public record RuntimeResolution(String selected, String requested, String effective,
                                    boolean degraded, String fallback, String reason,
                                    OpencodeServerProcess.Availability opencode,
                                    boolean preparing) {
    }
}
