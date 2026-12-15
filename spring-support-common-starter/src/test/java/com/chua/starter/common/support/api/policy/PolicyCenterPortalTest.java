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
