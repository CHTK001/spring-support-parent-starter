package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.aggregate.ApiAggregateAdvisor;
import com.chua.starter.common.support.api.cors.ApiCorsProperties;
import com.chua.starter.common.support.api.policy.modules.AggregatePolicyModule;
import com.chua.starter.common.support.api.policy.modules.CodecPolicyModule;
import com.chua.starter.common.support.api.policy.modules.CorsPolicyModule;
import com.chua.starter.common.support.api.policy.modules.GrayPolicyModule;
import com.chua.starter.common.support.api.policy.modules.NoncePolicyModule;
import com.chua.starter.common.support.api.policy.modules.PathPolicyModule;
import com.chua.starter.common.support.api.policy.modules.TimeWindowPolicyModule;
import com.chua.starter.common.support.api.properties.ApiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 统一策略中心装配（{@code plugin.policy.enable}，默认开启；关闭时各模块回落 YAML）。
 *
 * <p>装配内容：策略存储（默认文件模式）、{@link PolicyCenter} 台账、
 * 内置模块适配（cors/codec/nonce/path）、路径穿透过滤器注册、管理端点。
 * 外部模块（system 的限流/名单、oauth、common-ai 审查）以 {@link PolicyModule}
 * Bean 形式注册进来，本类统一收集后注册进台账，不复制它们的业务实现。</p>
 *
 * <p>存储不可用时（file 引擎未装配）整体降级：台账仍在内存工作，
 * 配置经 {@code plugin.policy.*} 与各 {@code plugin.api.*} 仍生效，
 * 只是重启不保。装配条件里对 datasource 做 {@code @ConditionalOnClass}，
 * 没引 utils datasource 的宿主直接走内存存储，不拖垮启动。</p>
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@AutoConfiguration
@EnableConfigurationProperties({PolicyProperties.class, PathTraversalProperties.class,
        AggregateProperties.class, TimeWindowProperties.class})
@ConditionalOnProperty(prefix = "plugin.policy", name = "enable", matchIfMissing = true)
public class PolicyAutoConfiguration {

    /**
     * 聚合切面顾问（{@code @ApiAggregate}，只管集合入参的批量转发一层）。
     *
     * @return 顾问
     */
    @Bean
    @ConditionalOnMissingBean(ApiAggregateAdvisor.class)
    public ApiAggregateAdvisor apiAggregateAdvisor() {
        return new ApiAggregateAdvisor();
    }

    /**
     * Aggregate 策略模块。
     *
     * @param aggregateProperties 聚合属性
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(AggregatePolicyModule.class)
    public AggregatePolicyModule aggregatePolicyModule(AggregateProperties aggregateProperties) {
        return new AggregatePolicyModule(aggregateProperties);
    }

    /**
     * Gray 策略模块（写回 {@link ApiProperties.GrayConfig}，与拦截器同一实例）。
     *
     * @param apiProperties {@code plugin.api.*} 属性
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(GrayPolicyModule.class)
    public GrayPolicyModule grayPolicyModule(ApiProperties apiProperties) {
        return new GrayPolicyModule(apiProperties);
    }

    /**
     * 路径解析：{@code ~} 展开为 user.home。
     *
     * @param raw 原始路径
     * @return 解析后的路径
     */
    static Path resolvePath(String raw) {
        return resolvePath(raw, null, false);
    }

    /**
     * 路径解析：{@code ~} 展开为 user.home；未显式配置且开启隔离时按应用名分目录。
     *
     * <p>「未显式配置」判据是空白或等于默认值（{@code ~/.chua/policy/policy.csv}）——
     * 用户写了别的路径一律原样使用，不做改写。</p>
     *
     * @param raw           原始路径
     * @param appName       {@code spring.application.name}（可空）
     * @param isolateByApp  是否按应用名隔离
     * @return 解析后的路径
     */
    static Path resolvePath(String raw, String appName, boolean isolateByApp) {
        String defaultValue = "~/.chua/policy/policy.csv";
        String value = raw == null || raw.isBlank() ? defaultValue : raw.trim();
        if (isolateByApp && appName != null && !appName.isBlank()
                && (value.equals(defaultValue) || value.isBlank())) {
            String app = appName.trim().replaceAll("[^A-Za-z0-9._-]", "_");
            value = "~/.chua/policy/" + app + "/policy.csv";
        }
        if (value.startsWith("~/")) {
            value = System.getProperty("user.home") + value.substring(1);
        } else if ("~".equals(value)) {
            value = System.getProperty("user.home");
        }
        return Paths.get(value);
    }

    /**
     * 策略存储（文件模式；file 引擎未装配时回落内存）。
     *
     * @param properties  策略中心配置
     * @param environment 环境（读 {@code spring.application.name} 做按应用隔离）
     * @return 存储实现
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(name = "com.chua.datasource.support.engine.FileEngine")
    public PolicyStore policyStore(PolicyProperties properties,
                                   org.springframework.core.env.Environment environment) {
        String appName = environment.getProperty("spring.application.name");
        Path file = resolvePath(properties.getFile(), appName, properties.isIsolateByApp());
        FilePolicyStore store = new FilePolicyStore(file);
        if (!store.available()) {
            log.warn("[policy] 文件策略存储不可用（{}），回落内存存储，重启不保", file);
        } else if (appName != null && !appName.isBlank() && properties.isIsolateByApp()) {
            log.info("[policy] 策略文件按应用隔离: app={} file={}", appName, file);
        }
        return store;
    }

    /**
     * 策略变更审计落盘（文件存储时与策略文件同目录，独立 CSV）。
     *
     * <p>内存存储（未引 datasource）没有文件位置，不注册本 Bean，
     * 策略中心回落内存环形队列。</p>
     *
     * @param store 策略存储
     * @return 审计存储；非文件存储返回 null（不注册）
     */
    @Bean
    @ConditionalOnMissingBean(PolicyAuditStore.class)
    public PolicyAuditStore policyAuditStore(PolicyStore store) {
        if (!(store instanceof FilePolicyStore fileStore) || fileStore.filePath() == null) {
            return null;
        }
        return new FilePolicyAuditStore(fileStore.filePath());
    }

    /**
     * 策略存储兜底（未引 datasource 时）。
     *
     * @return 内存存储
     */
    @Bean
    @ConditionalOnMissingBean(PolicyStore.class)
    @ConditionalOnMissingClass("com.chua.datasource.support.engine.FileEngine")
    public PolicyStore memoryPolicyStore() {
        return new MemoryPolicyStore();
    }

    /**
     * 时间区间过滤器 Bean（time-window 模块写回目标）。
     *
     * @param properties 时间区间 YAML 配置
     * @return 过滤器
     */
    @Bean
    @ConditionalOnMissingBean
    public TimeWindowFilter timeWindowFilter(TimeWindowProperties properties) {
        return new TimeWindowFilter(properties);
    }

    /**
     * 时间区间过滤器注册（路径穿透之后，顺序 MIN_VALUE+4）。
     *
     * <p>放在路径穿透之后：先判路径合法性，再判时间窗口，
     * 避免穿透请求先被时间窗口挡成 403 而看不出真实原因。</p>
     *
     * @param filter 过滤器
     * @return 注册 Bean
     */
    @Bean("policyTimeWindowFilterRegistration")
    @ConditionalOnMissingBean(name = "policyTimeWindowFilterRegistration")
    public FilterRegistrationBean<TimeWindowFilter> policyTimeWindowFilterRegistration(TimeWindowFilter filter) {
        FilterRegistrationBean<TimeWindowFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("policyTimeWindowFilter");
        registration.addUrlPatterns("/*");
        // ApiVersion(MIN) < Nonce(MIN+1) < CodecTrace(MIN+2) < PathTraversal(MIN+3) < 本过滤器(MIN+4)
        registration.setOrder(Integer.MIN_VALUE + 4);
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * Time-window 策略模块。
     *
     * @param filter 时间区间过滤器
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(TimeWindowPolicyModule.class)
    public TimeWindowPolicyModule timeWindowPolicyModule(TimeWindowFilter filter) {
        return new TimeWindowPolicyModule(filter);
    }

    /**
     * 策略管理端点（{@code /v2/policy-center/**}）。
     *
     * @param center 策略中心
     * @param store  策略存储
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(PolicyController.class)
    public PolicyController policyController(PolicyCenter center, PolicyStore store) {
        return new PolicyController(center, store);
    }

    /**
     * 策略中心门户。
     *
     * @param store      存储
     * @param auditStore 审计落盘存储（可缺失：缺失时只用内存环形）
     * @return 策略中心
     */
    @Bean
    @ConditionalOnMissingBean
    public PolicyCenter policyCenter(PolicyStore store, ObjectProvider<PolicyAuditStore> auditStore) {
        PolicyCenter center = new PolicyCenter(store);
        PolicyAuditStore audit = auditStore.getIfAvailable();
        if (audit != null) {
            center.setAuditStore(audit);
        }
        return center;
    }

    /**
     * 路径穿透过滤器 Bean（path 模块写回目标）。
     *
     * @param properties 路径穿透 YAML 配置
     * @return 过滤器
     */
    @Bean
    @ConditionalOnMissingBean
    public PathTraversalFilter pathTraversalFilter(PathTraversalProperties properties) {
        return new PathTraversalFilter(properties);
    }

    /**
     * 路径穿透过滤器注册（Nonce 之后、業務过滤器之前）。
     *
     * @param filter 过滤器
     * @return 注册 Bean
     */
    @Bean("policyPathTraversalFilterRegistration")
    @ConditionalOnMissingBean(name = "policyPathTraversalFilterRegistration")
    public FilterRegistrationBean<PathTraversalFilter> policyPathTraversalFilterRegistration(PathTraversalFilter filter) {
        FilterRegistrationBean<PathTraversalFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("policyPathTraversalFilter");
        registration.addUrlPatterns("/*");
        // ApiVersion(MIN) < Nonce(MIN+1) < CodecTrace(MIN+2) < 本过滤器(MIN+3)
        registration.setOrder(Integer.MIN_VALUE + 3);
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * CORS 策略模块。
     *
     * @param corsProperties CORS 属性
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(CorsPolicyModule.class)
    public CorsPolicyModule corsPolicyModule(ApiCorsProperties corsProperties) {
        return new CorsPolicyModule(corsProperties);
    }

    /**
     * Codec 策略模块。
     *
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(CodecPolicyModule.class)
    public CodecPolicyModule codecPolicyModule() {
        return new CodecPolicyModule();
    }

    /**
     * Nonce 策略模块。
     *
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(NoncePolicyModule.class)
    public NoncePolicyModule noncePolicyModule() {
        return new NoncePolicyModule();
    }

    /**
     * Path 策略模块。
     *
     * @param filter 路径穿透过滤器
     * @return 模块
     */
    @Bean
    @ConditionalOnMissingBean(PathPolicyModule.class)
    public PathPolicyModule pathPolicyModule(PathTraversalFilter filter) {
        return new PathPolicyModule(filter);
    }

    /**
     * 启动加载：把台账模块全部注册进策略中心，并按文件配置逐个应用一次。
     *
     * @param center   策略中心
     * @param modules  容器内全部策略模块 Bean（含外部模块）
     * @return 策略中心（供端点注入）
     */
    @Bean
    @ConditionalOnMissingBean
    public PolicyCenterRegistrar policyCenterRegistrar(PolicyCenter center,
                                                       ObjectProvider<List<PolicyModule>> modules) {
        center.registerAll(modules.getIfAvailable());
        int spiCount = center.registerSpiModules();
        List<com.chua.starter.common.support.api.policy.PolicyApplyResult> results = center.loadAllOnStartup();
        long ok = results.stream().filter(r -> r.applied()).count();
        log.info("[policy] 策略中心启动加载完成: 模块={}（SPI 追加 {}） 已生效={}",
                results.size(), spiCount, ok);
        return new PolicyCenterRegistrar(center);
    }

    /**
     * 策略文件外部变更轮询：手工改 {@code policy.csv} 后自动重载并重应用全部模块。
     *
     * <p>间隔取 {@code plugin.policy.watch-interval-ms}（默认 5s，&lt;=0 关闭）。
     * 守护线程随宿主进程退出；单次轮询异常只记日志不中断后续轮询。</p>
     *
     * @param center     策略中心
     * @param properties 策略中心配置
     * @return 调度线程（宿主停机由 JVM 退出回收）
     */
    @Bean
    @ConditionalOnMissingBean(name = "policyFileWatcher")
    public Thread policyFileWatcher(PolicyCenter center, PolicyProperties properties) {
        long interval = properties.getWatchIntervalMs();
        Thread watcher = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    center.reloadIfChanged();
                } catch (RuntimeException e) {
                    log.warn("[policy] 策略文件轮询异常: {}", e.getMessage());
                }
                try {
                    Thread.sleep(Math.max(1L, interval));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "policy-file-watcher");
        watcher.setDaemon(true);
        if (interval > 0) {
            watcher.start();
            log.info("[policy] 策略文件变更轮询已启动: 间隔={}ms", interval);
        }
        return watcher;
    }

    /**
     * 通用热更新编排门面（load → parse → validate → refresh 一条线）。
     *
     * <p>装配 policy 解析器与刷新器、setting 刷新器；容器内所有
     * {@link com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher} Bean
     * 一并注册（业务模块把自己的刷新器声明成 Bean 即可接入，不需要改本门面）。
     * 业务经本门面触发热更新，不再各自直调 {@code GlobalSettingFactory.set}
     * 或 {@code Upgrade.upgrade}。</p>
     *
     * @param center     策略中心
     * @param refreshers 容器内的刷新器 Bean（可空）
     * @return 热更新门面
     */
    @Bean
    @ConditionalOnMissingBean(com.chua.starter.common.support.api.hotupdate.HotUpdateFlow.class)
    public com.chua.starter.common.support.api.hotupdate.HotUpdateFlow hotUpdateFlow(
            PolicyCenter center,
            ObjectProvider<List<com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher>> refreshers) {
        com.chua.starter.common.support.api.hotupdate.HotUpdateFlow flow =
                new com.chua.starter.common.support.api.hotupdate.HotUpdateFlow();
        flow.setParser(new PolicyHotUpdateParser(center));
        flow.registerRefresher(new PolicyHotUpdateRefresher(center));
        flow.registerRefresher(new com.chua.starter.common.support.api.hotupdate.SettingHotUpdateRefresher());
        // Bean 刷新器最后注册（registerRefresher 前插），越具体的域越先命中
        List<com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher> beans =
                refreshers.getIfAvailable();
        if (beans != null) {
            for (com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher refresher : beans) {
                if (refresher != null
                        && !(refresher instanceof com.chua.starter.common.support.api.hotupdate.SettingHotUpdateRefresher)
                        && !(refresher instanceof PolicyHotUpdateRefresher)) {
                    flow.registerRefresher(refresher);
                }
            }
        }
        return flow;
    }

    /**
     * 策略中心保持器（启动加载的承载 Bean）。
     *
     * @param center 策略中心
     */
    public record PolicyCenterRegistrar(PolicyCenter center) {
    }
}
