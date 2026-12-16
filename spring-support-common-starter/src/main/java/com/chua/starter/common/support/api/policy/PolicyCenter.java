package com.chua.starter.common.support.api.policy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ApplicationEventPublisherAware;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一策略中心（门户）。
 *
 * <p>职责只有三件：① 模块注册台账（{@link PolicyModule}）；② 配置存取
 * （落 {@link PolicyStore}，默认文件模式）；③ 保存后通知模块
 * {@link PolicyModule#apply} 真实落运行时，并把「已生效 / 需重启」如实回执。
 * 业务规则不在这里实现：限流/黑白名单归 system，OAuth 配置归 oauth，
 * AI 审查归 common-ai，各自以 {@link PolicyModule} 适配器注册进来。</p>
 *
 * <p>配置优先级：文件策略（本中心）&gt; YAML（{@code plugin.policy.*} 与各模块
 * {@code plugin.api.*}）&gt; 代码默认。模块里读不到文件值时就用 YAML/默认值，
 * 不因策略文件缺失而报错。</p>
 */
@Slf4j
public class PolicyCenter implements ApplicationEventPublisherAware {

    /**
     * 模块台账（键 → 模块实现）。
     */
    private final Map<String, PolicyModule> modules = new ConcurrentHashMap<>();

    /**
     * 配置存储。
     */
    private final PolicyStore store;

    /**
     * 内存镜像（存储不可用或未落盘时的兜底，启动后由文件/ YAML 填充）。
     */
    private final Map<String, Map<String, Object>> memory = new ConcurrentHashMap<>();

    /**
     * 变更审计流水（内存环形，上限 500 条；密钥只记掩码）。
     * 进程重启清空，不落盘——落盘台账在 {@link PolicyStore}。
     */
    private final java.util.Deque<PolicyAuditEntry> audit = new java.util.ArrayDeque<>();

    /**
     * 审计落盘存储（可空：为空时只用内存环形）。
     */
    private volatile PolicyAuditStore auditStore;

    /**
     * 各模块最近一次应用结果（health 端点用，不触发重新应用）。
     */
    private final Map<String, PolicyApplyResult> lastResults = new ConcurrentHashMap<>();

    private static final int AUDIT_LIMIT = 500;

    /**
     * 事件发布器（容器装配注入；无容器时为 null，只记审计不发事件）。
     */
    private volatile ApplicationEventPublisher publisher;

    @Override
    public void setApplicationEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    /**
     * 装配审计落盘存储。
     *
     * @param auditStore 审计存储（null 表示只用内存环形）
     */
    public void setAuditStore(PolicyAuditStore auditStore) {
        this.auditStore = auditStore;
        if (auditStore != null) {
            log.info("[policy] 审计落盘已启用: available={}", auditStore.available());
        }
    }

    /**
     * 发布一次策略变更事件（无发布器时静默跳过，不拖垮保存）。
     */
    private void publishChange(String module, String configKey, String action,
                               String text, PolicyApplyResult result, String traceId) {
        ApplicationEventPublisher current = publisher;
        if (current == null) {
            return;
        }
        try {
            current.publishEvent(new PolicyChangeEvent(this, module, configKey, action,
                    PolicyAuditEntry.summarize(configKey, text),
                    result.applied(), result.requiresRestart(), traceId));
        } catch (RuntimeException e) {
            log.warn("[policy] 变更事件发布失败: {}.{} - {}", module, configKey, e.getMessage());
        }
    }

    /**
     * 构造。
     *
     * @param store 配置存储
     */
    public PolicyCenter(PolicyStore store) {
        this.store = store;
    }

    /**
     * 注册模块（同名后注册覆盖先注册，台账只保留一份）。
     *
     * @param module 模块实现
     */
    public void register(PolicyModule module) {
        if (module == null || module.name() == null) {
            return;
        }
        modules.put(module.name(), module);
        log.info("[policy] 策略模块已注册: {}（{}），键: {}", module.name(), module.displayName(), module.keys());
    }

    /**
     * 注册多个模块。
     *
     * @param modules 模块集合
     */
    public void registerAll(Collection<PolicyModule> modules) {
        if (modules == null) {
            return;
        }
        for (PolicyModule module : modules) {
            register(module);
        }
    }

    /**
     * 已注册模块台账。
     *
     * @return 模块键 → 实现
     */
    public Map<String, PolicyModule> modules() {
        return Map.copyOf(modules);
    }

    /**
     * 经 SPI 门户发现并注册模块（OSGi 后装包 / 独立 jar 提供者）。
     *
     * <p>只认 {@link PolicyModuleProvider}：{@link PolicyModule} 本身不按 SPI 遍历——
     * 内置模块多数需要运行时对象（过滤器/属性），而无参实例会以同名把 Spring Bean
     * 覆盖掉，静默换成一个没接线的对象。</p>
     *
     * <p>提供者或单个模块出错只记 WARN 并继续：后装包坏了不能让启动失败。</p>
     *
     * @return 新注册的模块数
     */
    public int registerSpiModules() {
        int before = modules.size();
        try {
            Map<String, PolicyModuleProvider> providers = com.chua.common.support.spi.ServiceProvider
                    .of(PolicyModuleProvider.class).list();
            for (Map.Entry<String, PolicyModuleProvider> entry : providers.entrySet()) {
                try {
                    Collection<PolicyModule> provided = entry.getValue().provide();
                    if (provided != null) {
                        registerAll(provided);
                    }
                    log.info("[policy] SPI 策略模块提供者已装载: {} 模块={}",
                            entry.getKey(), provided == null ? 0 : provided.size());
                } catch (RuntimeException e) {
                    log.warn("[policy] SPI 策略模块提供者 {} 装载失败: {}", entry.getKey(), e.getMessage());
                }
            }
        } catch (RuntimeException | LinkageError e) {
            log.debug("[policy] SPI 策略模块门户不可用（{}），只用容器 Bean", e.getMessage());
        }
        return modules.size() - before;
    }

    /**
     * 读取模块完整配置：文件策略优先，内存镜像兜底。
     *
     * @param module 模块键
     * @return 键 → 值（字符串/布尔/数字已归一）
     */
    public Map<String, Object> config(String module) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, String> stored = store.getModuleConfig(module);
        stored.forEach((key, value) -> result.put(key, normalize(value)));
        memory.getOrDefault(module, Map.of()).forEach(result::putIfAbsent);
        return result;
    }

    /**
     * 读取单个配置值。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 值，不存在返回 null
     */
    public Object get(String module, String configKey) {
        Object value = config(module).get(configKey);
        return value;
    }

    /**
     * 保存前校验单键（只校验、不落盘、不应用）。
     *
     * <p>未注册模块的键只能落存储、装配后生效——校验同样放行并在
     * {@code message} 里如实说明，不拦截。已注册模块调其
     * {@link PolicyModule#validate}。</p>
     *
     * @param module    模块键
     * @param configKey 键名
     * @param value     待保存值
     * @return 校验结果
     */
    public PolicyValidationResult validate(String module, String configKey, Object value) {
        PolicyModule target = modules.get(module);
        if (target == null) {
            return new PolicyValidationResult(module, true,
                    "策略模块未注册: " + module + "（已保存，装配对应模块后生效）");
        }
        // 键白名单：不在模块 keys() 里的键一律拒绝，避免拼错键名静默落盘、模块永远读不到
        if (configKey != null && !configKey.isBlank() && !target.keys().contains(configKey)) {
            return PolicyValidationResult.rejected(module,
                    "键 " + configKey + " 不属于模块 " + module + "（可用: " + target.keys() + "）");
        }
        try {
            return target.validate(configKey, value);
        } catch (RuntimeException e) {
            return PolicyValidationResult.rejected(module, "校验异常: " + e.getMessage());
        }
    }

    /**
     * 整模块批量校验（逐键；任一拒绝则整批拒绝文案里点名第一键）。
     *
     * @param module 模块键
     * @param config 键 → 值
     * @return 校验结果（valid=true 表示全部通过）
     */
    public PolicyValidationResult validateModule(String module, Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return PolicyValidationResult.ok(module);
        }
        for (Map.Entry<String, Object> entry : config.entrySet()) {
            PolicyValidationResult one = validate(module, entry.getKey(), entry.getValue());
            if (!one.valid()) {
                return PolicyValidationResult.rejected(module,
                        "键 " + entry.getKey() + " 校验拒绝: " + one.message());
            }
        }
        return PolicyValidationResult.ok(module);
    }

    /**
     * 保存单键并立即通知模块应用（热更新）。
     *
     * <p>先校验后落盘：模块 {@link PolicyModule#validate} 拒绝时不落盘、
     * 不进内存镜像、不触发 apply，返回 {@code applied=false} 并点明原因。</p>
     *
     * @param module      模块键
     * @param configKey   键名
     * @param value       值（布尔/数字/字符串/列表，列表以逗号分隔落盘）
     * @param valueType   值类型提示
     * @param description 说明
     * @return 应用结果（未注册模块返回 applied=false 且说明原因）
     */
    public PolicyApplyResult save(String module, String configKey, Object value, String valueType, String description) {
        PolicyValidationResult check = validate(module, configKey, value);
        if (!check.valid()) {
            return new PolicyApplyResult(module, false, false, check.message());
        }
        String text = flatten(value);
        store.put(module, configKey, text, valueType == null ? inferType(value) : valueType, description);
        memory.computeIfAbsent(module, key -> new ConcurrentHashMap<>()).put(configKey, normalize(text));
        PolicyApplyResult result = applyTo(module);
        String traceId = PolicyTraceContext.current(null);
        appendAudit(module, configKey, "save", text, result, traceId);
        publishChange(module, configKey, "save", text, result, traceId);
        return result;
    }

    /**
     * 删除单键并重新应用模块（回落 YAML/默认）。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 应用结果
     */
    public PolicyApplyResult delete(String module, String configKey) {
        store.delete(module, configKey);
        Map<String, Object> mirror = memory.get(module);
        if (mirror != null) {
            mirror.remove(configKey);
        }
        PolicyApplyResult result = applyTo(module);
        String traceId = PolicyTraceContext.current(null);
        appendAudit(module, configKey, "delete", "", result, traceId);
        publishChange(module, configKey, "delete", "", result, traceId);
        return result;
    }

    /**
     * 追记一条变更审计（密钥只记掩码；环形上限见 {@link #AUDIT_LIMIT}）。
     * 日志带 traceId=MDC 串联键，同一请求的审计/事件/业务日志可按 traceId 对齐。
     */
    private void appendAudit(String module, String configKey, String action,
                             String text, PolicyApplyResult result) {
        appendAudit(module, configKey, action, text, result, PolicyTraceContext.current(null));
    }

    private void appendAudit(String module, String configKey, String action,
                             String text, PolicyApplyResult result, String traceId) {
        PolicyAuditEntry entry = new PolicyAuditEntry(module, configKey, action,
                PolicyAuditEntry.summarize(configKey, text),
                result.applied(), result.requiresRestart(), java.time.Instant.now(), traceId);
        synchronized (audit) {
            audit.addLast(entry);
            while (audit.size() > AUDIT_LIMIT) {
                audit.removeFirst();
            }
        }
        PolicyAuditStore store = this.auditStore;
        if (store != null && store.available()) {
            store.append(entry);
        }
        log.info("[policy] 变更审计: {}.{} {} applied={} requiresRestart={} traceId={}",
                module, configKey, action, result.applied(), result.requiresRestart(), traceId);
    }

    /**
     * 变更审计流水（新→旧，最多 limit 条）。
     *
     * <p>装配了落盘存储时优先读文件（重启可查、跨进程可见）；
     * 未装配或文件不可用时回落内存环形。</p>
     *
     * @param limit 最多条数
     * @return 审计条目列表（新→旧）
     */
    public List<PolicyAuditEntry> auditLog(int limit) {
        int max = limit <= 0 ? AUDIT_LIMIT : Math.min(limit, AUDIT_LIMIT);
        PolicyAuditStore store = this.auditStore;
        if (store != null && store.available()) {
            List<PolicyAuditEntry> persisted = store.tail(max);
            if (!persisted.isEmpty()) {
                return persisted;
            }
        }
        List<PolicyAuditEntry> snapshot;
        synchronized (audit) {
            snapshot = new ArrayList<>(audit);
        }
        List<PolicyAuditEntry> result = new ArrayList<>();
        for (int i = snapshot.size() - 1; i >= 0 && result.size() < max; i--) {
            result.add(snapshot.get(i));
        }
        return result;
    }

    /**
     * 台账导出（供备份 / 迁移 / 前端下载）。
     *
     * @return 全部策略行
     */
    public List<PolicyRow> exportRows() {
        return store.listAll();
    }

    /**
     * 台账导入：逐行校验后落盘，返回逐行结果（不中断整批）。
     *
     * @param rows 行数据（module/configKey/configValue/valueType/description）
     * @return 逐行应用结果
     */
    public List<PolicyApplyResult> importRows(List<Map<String, Object>> rows) {
        List<PolicyApplyResult> results = new ArrayList<>();
        if (rows == null) {
            return results;
        }
        for (Map<String, Object> row : rows) {
            String module = stringOf(row.get("module"));
            String key = stringOf(row.get("configKey"));
            if (module.isBlank() || key.isBlank()) {
                results.add(new PolicyApplyResult(module, false, false, "行缺少 module/configKey"));
                continue;
            }
            results.add(save(module, key, row.get("configValue"),
                    stringOf(row.get("valueType")), stringOf(row.get("description"))));
        }
        return results;
    }

    /**
     * 模块健康快照：已注册模块 + 最近一次应用结果（不回读、不重新应用）。
     *
     * @return 每模块一行
     */
    public List<Map<String, Object>> health() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PolicyModule module : modules.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("module", module.name());
            row.put("displayName", module.displayName());
            row.put("keys", module.keys());
            PolicyApplyResult last = lastResults.get(module.name());
            row.put("applied", last != null && last.applied());
            row.put("requiresRestart", last != null && last.requiresRestart());
            row.put("message", last == null ? "尚未应用（等待启动加载或保存）" : last.message());
            row.put("config", config(module.name()).keySet());
            result.add(row);
        }
        return result;
    }

    /**
     * 策略快照列表（仅文件存储支持；其它存储返回空）。
     *
     * @return 快照文件名（新→旧）
     */
    public List<String> snapshots() {
        return store instanceof FilePolicyStore fileStore
                ? fileStore.listSnapshots() : List.of();
    }

    /**
     * 回滚到指定快照（仅文件存储支持），回滚后逐模块重新应用。
     *
     * @param name 快照文件名
     * @return 逐模块应用结果；快照不存在或存储不支持时返回单条失败
     */
    public List<PolicyApplyResult> rollback(String name) {
        if (!(store instanceof FilePolicyStore fileStore)) {
            return List.of(new PolicyApplyResult("", false, false, "当前存储不支持快照回滚"));
        }
        if (!fileStore.restore(name)) {
            return List.of(new PolicyApplyResult(name, false, false, "快照不存在或恢复失败: " + name));
        }
        log.info("[policy] 已回滚到快照 {}，重新应用全部模块", name);
        return loadAllOnStartup();
    }

    private static String stringOf(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /**
     * 检查存储文件是否被外部改过；改过则重载并逐模块重应用。
     *
     * <p>文件存储时轮询（{@code plugin.policy.watch-interval-ms}，默认 5s）调用本方法：
     * 无变更直接返回空列表；有变更走 {@link FilePolicyStore#reload} 后
     * 对全部已注册模块逐个 apply，手工改 {@code policy.csv} 即可热生效，
     * 不必重启、也不必再点页面上的「重新应用」。</p>
     *
     * @return 有变更时的逐模块应用结果；无变更返回空列表
     */
    public List<PolicyApplyResult> reloadIfChanged() {
        if (!(store instanceof FilePolicyStore fileStore) || !fileStore.externallyChanged()) {
            return List.of();
        }
        if (!fileStore.reload()) {
            return List.of();
        }
        log.info("[policy] 检测到策略文件外部变更，已重载并重新应用全部模块");
        List<PolicyApplyResult> results = loadAllOnStartup();
        String traceId = PolicyTraceContext.current(null);
        for (PolicyApplyResult one : results) {
            publishChange(one.module(), "", "reload", "", one, traceId);
        }
        return results;
    }

    /**
     * 启动时把文件中的配置逐模块应用一次。
     *
     * @return 逐模块应用结果
     */
    public List<PolicyApplyResult> loadAllOnStartup() {
        List<PolicyApplyResult> results = new ArrayList<>();
        for (String name : modules.keySet()) {
            results.add(applyTo(name));
        }
        return results;
    }

    /**
     * 把模块当前配置推给模块实现应用。
     *
     * @param module 模块键
     * @return 应用结果
     */
    private PolicyApplyResult applyTo(String module) {
        PolicyModule target = modules.get(module);
        if (target == null) {
            return new PolicyApplyResult(module, false, false,
                    "策略模块未注册: " + module + "（已保存，装配对应模块后生效）");
        }
        try {
            PolicyApplyResult result = target.apply("save", config(module));
            lastResults.put(module, result);
            log.info("[policy] 模块 {} 应用完成: applied={}, requiresRestart={}, note={}",
                    module, result.applied(), result.requiresRestart(), result.message());
            return result;
        } catch (RuntimeException e) {
            log.warn("[policy] 模块 {} 应用失败: {}", module, e.getMessage());
            PolicyApplyResult failed = new PolicyApplyResult(module, false, false, "应用失败: " + e.getMessage());
            lastResults.put(module, failed);
            return failed;
        }
    }

    /**
     * 值文本归一：布尔/数字转原生形态，其余保持字符串。
     *
     * @param text 值文本
     * @return 归一后的值
     */
    public static Object normalize(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return Boolean.FALSE;
        }
        try {
            if (trimmed.contains(".")) {
                return Double.parseDouble(trimmed);
            }
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            return text;
        }
    }

    /**
     * 值落盘形态：列表逗号分隔，其余标准文本。
     *
     * @param value 原值
     * @return 文本
     */
    public static String flatten(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Collection<?> collection) {
            List<String> parts = new ArrayList<>();
            for (Object item : collection) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    parts.add(String.valueOf(item).trim());
                }
            }
            return String.join(",", parts);
        }
        return String.valueOf(value);
    }

    /**
     * 按值推断类型提示。
     *
     * @param value 原值
     * @return boolean / number / list / string
     */
    public static String inferType(Object value) {
        if (value instanceof Boolean) {
            return "boolean";
        }
        if (value instanceof Number) {
            return "number";
        }
        if (value instanceof Collection<?>) {
            return "list";
        }
        return "string";
    }
}
