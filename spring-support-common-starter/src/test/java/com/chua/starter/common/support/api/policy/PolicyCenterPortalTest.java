package com.chua.starter.common.support.api.policy;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.starter.common.support.api.cors.ApiCorsProperties;
import com.chua.starter.common.support.api.cors.DynamicCorsConfigurationSource;
import com.chua.starter.common.support.api.decode.ApiRequestDecodeSetting;
import com.chua.starter.common.support.api.policy.modules.CodecPolicyModule;
import com.chua.starter.common.support.api.policy.modules.CorsPolicyModule;
import com.chua.starter.common.support.api.policy.modules.PathPolicyModule;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.cors.CorsConfiguration;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 统一策略中心门户测试：入口 = {@link PolicyCenter}。
 *
 * <p>只经门户的公开 API 断言业务结论：保存即落存储且模块应用完成
 * （CORS 属性变、Codec 全局开关变、路径过滤器配置变），动态 CORS 源
 * 在属性变更后立刻按新方法/来源判定，文件存储重启后读回。
 * 不 mock 产品逻辑；请求对象用 JDK 动态代理（仅替身 servlet 容器，不新增测试依赖）。</p>
 */
class PolicyCenterPortalTest {

    /**
     * 每例独立的 CORS 属性（门户入口装配用）。
     */
    private ApiCorsProperties corsProperties;

    /**
     * 路径穿透过滤器（path 模块写回目标）。
     */
    private PathTraversalFilter pathFilter;

    /**
     * 本例策略中心（内存存储，不落盘测文件链路）。
     */
    private PolicyCenter center;

    /**
     * 每例前重置：全局设置工厂的 config 分组会被 Codec 模块改写，需先清掉新实例。
     */
    @BeforeEach
    void setUp() {
        corsProperties = new ApiCorsProperties();
        corsProperties.setAllowedOrigins(new java.util.HashSet<>(Set.of("https://app.example.com")));
        PathTraversalProperties pathProps = new PathTraversalProperties();
        pathFilter = new PathTraversalFilter(pathProps);
        center = new PolicyCenter(new MemoryPolicyStore());
        center.register(new CorsPolicyModule(corsProperties));
        center.register(new CodecPolicyModule());
        center.register(new PathPolicyModule(pathFilter));
    }

    /**
     * 门户保存 CORS 方法 → 属性与动态源判定同步生效（预检按新方法列表判定）。
     */
    @Test
    void saveCorsMethodsAppliesImmediately() {
        PolicyApplyResult result = center.save("cors", "allowedMethods", List.of("GET", "POST"), "list", "");
        assertTrue(result.applied(), "CORS 保存必须返回已生效，实际 " + result.message());
        assertEquals(Set.of("GET", "POST"), corsProperties.getAllowedMethods());

        DynamicCorsConfigurationSource source = new DynamicCorsConfigurationSource(corsProperties);
        HttpServletRequest request = request("/api/x");
        CorsConfiguration config = source.getCorsConfiguration(request);
        assertNotNull(config, "动态源必须给出配置");
        assertEquals(List.of("GET", "POST"), config.getAllowedMethods(),
                "预检方法清单应只含刚保存的 GET/POST，实际 " + config.getAllowedMethods());

        // 列表收窄成空 = 全部方法
        center.save("cors", "allowedMethods", "", "list", "");
        CorsConfiguration all = source.getCorsConfiguration(request);
        assertNotNull(all);
        assertTrue(all.getAllowedMethods().contains("*"), "空列表应回落全部方法，实际 " + all.getAllowedMethods());
    }

    /**
     * 门户保存来源白名单 → 动态源立刻放行新来源、且不放行清单外来源。
     */
    @Test
    void saveOriginsAppliesImmediately() {
        center.save("cors", "allowedOrigins", "https://new.example.com", "list", "");
        DynamicCorsConfigurationSource source = new DynamicCorsConfigurationSource(corsProperties);
        CorsConfiguration config = source.getCorsConfiguration(request("/api/x"));
        assertNotNull(config);
        assertTrue(config.getAllowedOriginPatterns().contains("https://new.example.com"),
                "新来源应立即出现在允许清单，实际 " + config.getAllowedOriginPatterns());
        assertFalse(config.getAllowedOriginPatterns().contains("https://app.example.com"),
                "旧来源已替换，不应在清单中，实际 " + config.getAllowedOriginPatterns());
    }

    /**
     * WS 路径恒全放行（不受来源清单影响）。
     */
    @Test
    void wsPathAlwaysAllowed() {
        DynamicCorsConfigurationSource source = new DynamicCorsConfigurationSource(corsProperties);
        CorsConfiguration config = source.getCorsConfiguration(request("/ws/terminal"));
        assertNotNull(config);
        assertTrue(config.getAllowedOriginPatterns().contains("*"), "/ws/** 必须全放行");
    }

    /**
     * 门户保存 Codec 开关 → 全局运行时对象同步（下一次请求即按新开关执行）。
     */
    @Test
    void saveCodecSwitchAppliesToRuntime() {
        center.save("codec", "CodecRequestOpen", true, "boolean", "");
        center.save("codec", "CodecTraceOpen", true, "boolean", "");
        ApiRequestDecodeSetting setting = GlobalSettingFactory.getInstance()
                .get("config", ApiRequestDecodeSetting.class);
        assertNotNull(setting, "Codec 模块必须把运行时对象登记进 config 分组");
        assertTrue(setting.isCodecRequestOpen(), "CodecRequestOpen 保存后运行时必须为 true");
        assertTrue(setting.isCodecTraceOpen(), "CodecTraceOpen 保存后运行时必须为 true");
    }

    /**
     * 非法 CodecType 在保存时被拒绝（不写坏运行时）。
     */
    @Test
    void saveInvalidCodecTypeRejected() {
        center.save("codec", "CodecType", "aes", "string", "");
        PolicyApplyResult result = center.save("codec", "CodecType", "rot13", "string", "");
        assertFalse(result.applied(), "非法算法保存必须返回未生效");
        ApiRequestDecodeSetting setting = GlobalSettingFactory.getInstance()
                .get("config", ApiRequestDecodeSetting.class);
        assertEquals("aes", setting.getCodecType(), "非法值不得覆盖已生效算法");
    }

    /**
     * 门户保存路径穿透开关 → 过滤器运行时配置同步。
     */
    @Test
    void savePathTraversalApplies() {
        PolicyApplyResult result = center.save("path", "enabled", false, "boolean", "");
        assertTrue(result.applied());
        assertFalse(pathFilter.config().enable(), "enabled=false 保存后过滤器应停用");
        center.save("path", "excludePaths", "/health/**,/ready", "list", "");
        assertTrue(pathFilter.config().excludePaths().contains("/health/**"),
                "豁免清单应包含 /health/**，实际 " + pathFilter.config().excludePaths());
    }

    /**
     * 路径穿透判定：完整 URL 的协议头双斜杠不算穿透，真双斜杠/上跳仍拦。
     */
    @Test
    void pathTraversalJudgement() {
        assertFalse(PathTraversalFilter.isTraversal("http://127.0.0.1:8082/ms/server/host"),
                "完整 URL 的 http:// 协议头不得判穿透");
        assertFalse(PathTraversalFilter.isTraversal("/ms/server/host"),
                "正常路径不得判穿透");
        assertTrue(PathTraversalFilter.isTraversal("/ms//server/host"),
                "path 段双斜杠必须判穿透");
        assertTrue(PathTraversalFilter.isTraversal("/ms/../secret"),
                ".. 段必须判穿透");
        assertTrue(PathTraversalFilter.isTraversal("/ms/%2e%2e/secret"),
                "%2e%2e 段必须判穿透");
    }

    /**
     * 未注册模块保存只落存储并如实回执未生效（不伪装）。
     */
    @Test
    void saveUnregisteredModuleHonest() {
        PolicyApplyResult result = center.save("ghost", "someKey", "v", "string", "");
        assertFalse(result.applied(), "未注册模块不得报已生效");
        assertEquals("v", center.get("ghost", "someKey"), "值仍应落存储供后续装配读取");
    }

    /**
     * 文件模式存储：写入后新实例读回（真实落盘回读）。
     *
     * @param dir 临时目录
     * @throws Exception 文件读写异常向上抛
     */
    @Test
    void fileStoreRoundTrip(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("policy.csv");
        FilePolicyStore first = new FilePolicyStore(file);
        assertTrue(first.available(), "临时文件策略存储必须可用");
        first.put("cors", "allowedMethods", "GET,POST", "list", "允许方法");
        first.put("codec", "CodecRequestOpen", "true", "boolean", "请求加密");

        FilePolicyStore second = new FilePolicyStore(file);
        assertTrue(second.available());
        assertEquals("GET,POST", second.get("cors", "allowedMethods"), "重启读回应得到刚落盘的方法清单");
        assertEquals("true", second.get("codec", "CodecRequestOpen"));
        Map<String, String> cors = second.getModuleConfig("cors");
        assertEquals(1, cors.size(), "cors 模块应只有一行，实际 " + cors);
        assertEquals(2, second.listAll().size(), "两模块共两行");
    }

    /**
     * 删键回落默认：删除后 Codec 运行时对象保持不变（删键不凭空写默认值）。
     */
    @Test
    void deleteKeyFallsBack() {
        center.save("codec", "CodecRequestOpen", true, "boolean", "");
        PolicyApplyResult result = center.delete("codec", "CodecRequestOpen");
        assertTrue(result.applied());
        assertNull(center.get("codec", "CodecRequestOpen"), "删后门户读不到该键");
    }

    /**
     * 动态注册：registerAll 批量入台账、同名后注册覆盖先注册、null 安全跳过。
     */
    @Test
    void registerAllAndOverwrite() {
        PolicyCenter fresh = new PolicyCenter(new MemoryPolicyStore());
        fresh.registerAll(null);
        fresh.register(null);
        ApiCorsProperties first = new ApiCorsProperties();
        ApiCorsProperties second = new ApiCorsProperties();
        fresh.register(new CorsPolicyModule(first));
        fresh.register(new CorsPolicyModule(second));
        assertEquals(1, fresh.modules().size(), "同名模块只保留一份台账");
        PolicyApplyResult result = fresh.save("cors", "allowedMethods", List.of("PUT"), "list", "");
        assertTrue(result.applied());
        assertEquals(Set.of("PUT"), second.getAllowedMethods(), "后注册者应接管应用");
        assertTrue(first.getAllowedMethods().isEmpty(), "先注册者不得再被应用");
    }

    /**
     * 启动加载：loadAllOnStartup 逐模块应用当前配置（含未保存过配置的空模块）。
     */
    @Test
    void loadAllOnStartupAppliesEachModule() {
        center.save("cors", "allowedOrigins", "https://boot.example.com", "list", "");
        corsProperties.setAllowedOrigins(new java.util.HashSet<>(Set.of("https://stale.example.com")));
        List<PolicyApplyResult> results = center.loadAllOnStartup();
        assertEquals(3, results.size(), "应逐模块回执，实际 " + results);
        assertTrue(results.stream().allMatch(r -> r.applied()), "启动应用应全部生效，实际 " + results);
        assertTrue(corsProperties.getAllowedOrigins().contains("https://boot.example.com"),
                "启动加载应把文件值写回运行时，实际 " + corsProperties.getAllowedOrigins());
    }

    /**
     * 保存前校验：非法 CodecType 在 validate 与 save 两路都被拒且不落盘。
     */
    @Test
    void validateRejectsInvalidCodecTypeWithoutPersisting() {
        PolicyValidationResult rejected = center.validate("codec", "CodecType", "rot13");
        assertFalse(rejected.valid(), "非法算法必须在校验阶段被拒");
        PolicyApplyResult saveResult = center.save("codec", "CodecType", "rot13", "string", "");
        assertFalse(saveResult.applied(), "校验拒绝的保存必须返回未生效");
        assertNull(center.get("codec", "CodecType"), "被拒的值不得落盘");
        PolicyValidationResult moduleCheck = center.validateModule("codec",
                Map.of("CodecType", "aes", "CodecRequestOpen", true));
        assertTrue(moduleCheck.valid(), "整模块合法值应通过校验，实际 " + moduleCheck.message());
    }

    /**
     * 审计流水：save/delete 各记一条（新在前），密钥只记掩码。
     */
    @Test
    void auditLogRecordsSaveAndDelete() {
        center.save("cors", "allowedMethods", List.of("GET"), "list", "");
        center.save("codec", "CodecRequestKey", "s3cr3t-value", "string", "");
        center.delete("cors", "allowedMethods");
        List<PolicyAuditEntry> log = center.auditLog(10);
        assertEquals(3, log.size(), "应记三条审计，实际 " + log);
        assertEquals("delete", log.get(0).action(), "流水应新在前");
        String secretSummary = log.stream()
                .filter(e -> "CodecRequestKey".equals(e.configKey()))
                .findFirst().orElseThrow().valueSummary();
        assertEquals("******", secretSummary, "密钥审计只记掩码");
        assertFalse(log.toString().contains("s3cr3t"), "审计不得含密钥原文");
    }

    /**
     * 审计端点视图：{@code /audit} 必须回显 traceId 与模块/键/动作。
     *
     * <p>此断言锁的是控制器视图映射——先前只测 {@link PolicyCenter#auditLog}，
     * 视图漏 {@code traceId} 时单测仍绿，导致页面无法按 traceId 串联审计与日志。
     * 2026-12-15 本地真链路发现并修复，这里补上门户级防回归。</p>
     */
    @Test
    void auditEndpointViewIncludesTraceId() {
        PolicyTraceContext.bind("trace-audit-view");
        try {
            center.save("codec", "CodecType", "aes", "string", "");
        } finally {
            PolicyTraceContext.unbind();
        }
        PolicyController controller = new PolicyController(center, new MemoryPolicyStore());
        List<Map<String, Object>> rows = controller.audit(100, null, null).getData();
        assertEquals(1, rows.size(), "审计端点应回 1 条，实际 " + rows);
        assertEquals("trace-audit-view", rows.get(0).get("traceId"),
                "审计视图必须回显 traceId，实际 " + rows.get(0));
        assertEquals("codec", rows.get(0).get("module"));
        assertEquals("CodecType", rows.get(0).get("configKey"));
        assertEquals("save", rows.get(0).get("action"));
        assertEquals("aes", rows.get(0).get("valueSummary"));
    }

    /**
     * 灰度模块：保存即写回运行时（百分比/白名单），越界百分比保存前被拒。
     */
    @Test
    void grayModuleHotAppliesAndValidates() {
        com.chua.starter.common.support.api.properties.ApiProperties props =
                new com.chua.starter.common.support.api.properties.ApiProperties();
        PolicyCenter grayCenter = new PolicyCenter(new MemoryPolicyStore());
        grayCenter.register(new com.chua.starter.common.support.api.policy.modules.GrayPolicyModule(props));

        PolicyValidationResult rejected = grayCenter.validate("gray", "defaultPercentage", 150);
        assertFalse(rejected.valid(), "百分比越界必须在校验阶段被拒");
        PolicyApplyResult badSave = grayCenter.save("gray", "defaultPercentage", 150, "number", "");
        assertFalse(badSave.applied(), "越界保存必须未生效");
        assertEquals(0, props.getGray().getDefaultPercentage(), "被拒值不得写回运行时");

        PolicyApplyResult ok = grayCenter.save("gray", "defaultPercentage", 30, "number", "");
        assertTrue(ok.applied(), "合法百分比必须生效，实际 " + ok.message());
        assertEquals(30, props.getGray().getDefaultPercentage());
        grayCenter.save("gray", "globalUsers", "alice,bob", "list", "");
        assertEquals(List.of("alice", "bob"), props.getGray().getGlobalUsers(),
                "白名单列表应写回运行时");
    }

    /**
     * 文件外部变更感知：手工改文件后 reloadIfChanged 重载并重应用。
     *
     * @param dir 临时目录
     * @throws Exception 文件读写异常向上抛
     */
    @Test
    void fileExternalChangeReloadsAndReapplies(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("policy.csv");
        FilePolicyStore store = new FilePolicyStore(file);
        assertTrue(store.available());
        ApiCorsProperties props = new ApiCorsProperties();
        props.setAllowedOrigins(new java.util.HashSet<>(Set.of("https://before.example.com")));
        PolicyCenter fileCenter = new PolicyCenter(store);
        fileCenter.register(new CorsPolicyModule(props));
        fileCenter.save("cors", "allowedOrigins", "https://saved.example.com", "list", "");
        assertTrue(props.getAllowedOrigins().contains("https://saved.example.com"));

        // 手工改文件（绕过本类写入，等价于运维直接编辑 policy.csv）
        String content = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
        String edited = content.replace("https://saved.example.com", "https://manual.example.com");
        java.nio.file.Files.writeString(file, edited, java.nio.charset.StandardCharsets.UTF_8);
        // 确保 mtime 与上次快照不同（同秒写入时强制推后）
        java.nio.file.Files.setLastModifiedTime(file,
                java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));

        List<PolicyApplyResult> results = fileCenter.reloadIfChanged();
        assertFalse(results.isEmpty(), "外部变更后必须重应用");
        assertTrue(props.getAllowedOrigins().contains("https://manual.example.com"),
                "手工改的值应已写回运行时，实际 " + props.getAllowedOrigins());
        assertTrue(fileCenter.reloadIfChanged().isEmpty(), "无后续变更时不应重复重应用");
    }

    /**
     * 键元数据（前端出控件用）必须自洽：只声明本模块 keys() 里有的键，
     * 且枚举类型的选项非空。
     */
    @Test
    void keyMetasOnlyReferenceDeclaredKeys() {
        CodecPolicyModule codec = new CodecPolicyModule();
        assertFalse(codec.keyMetas().isEmpty(), "codec 必须提供键元数据（前端按类型出控件）");
        for (Map.Entry<String, PolicyKeyMeta> entry : codec.keyMetas().entrySet()) {
            assertTrue(codec.keys().contains(entry.getKey()),
                    "codec 元数据声明了未注册的键: " + entry.getKey());
            if ("enum".equals(entry.getValue().type())) {
                assertFalse(entry.getValue().options().isEmpty(),
                        "枚举键必须带可选值: " + entry.getKey());
            }
        }
        PolicyKeyMeta codecType = codec.keyMetas().get("CodecType");
        assertNotNull(codecType, "CodecType 必须有元数据");
        assertEquals(List.of("aes", "keylog"), codecType.options(),
                "CodecType 的可选值应与校验口径一致，实际 " + codecType.options());
        assertTrue(codecType.hot(), "CodecType 是热更项");
    }

    /**
     * 构造一条只含 URI 的模拟请求。
     *
     * @param uri 请求 URI
     * @return 模拟请求
     */
    private HttpServletRequest request(String uri) {
        return (HttpServletRequest) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getRequestURI" -> uri;
                    case "getMethod" -> "OPTIONS";
                    case "getHeader" -> null;
                    case "getHeaders" -> java.util.Collections.emptyEnumeration();
                    case "getHeaderNames" -> java.util.Collections.emptyEnumeration();
                    case "toString" -> "PolicyCenterPortalTestRequest[" + uri + "]";
                    default -> {
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) {
                            yield false;
                        }
                        if (type == int.class) {
                            yield 0;
                        }
                        if (type == long.class) {
                            yield 0L;
                        }
                        yield null;
                    }
                });
    }
}
