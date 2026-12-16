package com.chua.starter.common.support.api.policy;

import com.chua.starter.common.support.api.aggregate.AggregateExecutor;
import com.chua.starter.common.support.api.annotations.ApiAggregate;
import com.chua.starter.common.support.api.policy.modules.AggregatePolicyModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 接口聚合门户测试：入口 = {@link AggregateExecutor} 批量转发门面
 * （业务里通过 {@code @ApiAggregate} + {@code ApiAggregateAdvisor} 使用同一门面）。
 *
 * <p>只经门户公开 API 断言业务结论：集合入参逐元素转发、列表合并去重保序、
 * 超限拒绝、部分失败容错、并行合并、非集合入参拒绝。不 mock 产品逻辑：
 * 两个假 target 是真实的同名单元素方法实现（只替换外部数据源）。</p>
 */
class ApiAggregatePortalTest {

    /** 被测批量门面（本类里的假业务实现，注解即契约）。 */
    static class UserFacade {
        int batchCalls;

        @ApiAggregate(value = "user-by-ids", targets = {"profileTarget", "orderTarget"}, key = "id")
        public List<String> findByIds(Collection<Long> ids) {
            batchCalls++;
            return new ArrayList<>();
        }

        @ApiAggregate(value = "user-by-ids-strict", targets = {"profileTarget", "brokenTarget"},
                partialFailureTolerant = false)
        public List<String> findByIdsStrict(Collection<Long> ids) {
            return new ArrayList<>();
        }

        @ApiAggregate(value = "user-by-ids-tolerant", targets = {"profileTarget", "brokenTarget"},
                partialFailureTolerant = true)
        public List<String> findByIdsTolerant(Collection<Long> ids) {
            return new ArrayList<>();
        }

        @ApiAggregate(value = "user-by-ids-parallel", targets = {"profileTarget", "orderTarget"},
                parallel = true, key = "id")
        public List<String> findByIdsParallel(Collection<Long> ids) {
            return new ArrayList<>();
        }

        @ApiAggregate(value = "user-by-ids-single", targets = {"scalarTarget"})
        public String findOneById(Long id) {
            return "single";
        }
    }

    /** 第一个 target：把 id 查成 profile:<id> 列表。 */
    public static class ProfileTarget {
        public List<String> findByIds(Long id) {
            return List.of("profile:" + id);
        }

        public String findByIdsStrict(Long id) {
            return "profile:" + id;
        }

        public String findByIdsTolerant(Long id) {
            return "profile:" + id;
        }

        public String findByIdsParallel(Long id) {
            return "profile:" + id;
        }
    }

    /** 第二个 target：返回 order:<id>，且与 profile 有重叠 id 用于验去重。 */
    public static class OrderTarget {
        public List<String> findByIds(Long id) {
            return List.of("order:" + id, "profile:" + id);
        }

        public String findByIdsParallel(Long id) {
            return "order:" + id;
        }
    }

    /** 总是抛错的 target（验部分失败容错与不容错）。 */
    public static class BrokenTarget {
        public String findByIdsStrict(Long id) {
            throw new IllegalStateException("下游不可用");
        }

        public String findByIdsTolerant(Long id) {
            throw new IllegalStateException("下游不可用");
        }
    }

    /** 单值返回 target（验非集合透传）。 */
    public static class ScalarTarget {
        public String findOneById(Long id) {
            return "scalar:" + id;
        }
    }

    private AggregateProperties properties;
    private Map<String, Object> beans;

    @BeforeEach
    void setUp() {
        properties = new AggregateProperties();
        properties.setMaxElementsPerCall(10);
        beans = Map.of(
                "profileTarget", new ProfileTarget(),
                "orderTarget", new OrderTarget(),
                "brokenTarget", new BrokenTarget(),
                "scalarTarget", new ScalarTarget());
    }

    /**
     * 集合入参逐元素转发到每个 target，合并去重保序：
     * 按 target 声明序整批归并（profile 全部在前，order 全部在后），
     * order 里的重复 profile:<id> 只留一份（首现顺序）。
     */
    @Test
    void aggregateMergesDedupKeepsOrder() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findByIds", Collection.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L, 2L)});
        Object merged = executor.aggregate(annotation, method, elements);
        assertEquals(List.of("profile:1", "profile:2", "order:1", "order:2"), merged,
                "两 target 合并应去重保序（按 target 声明序整批归并），实际 " + merged);
    }

    /**
     * 超上限整次拒绝，不截断不丢元素。
     */
    @Test
    void aggregateRejectsOverLimit() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findByIds", Collection.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        List<Long> ids = new ArrayList<>();
        for (long i = 0; i < 11; i++) {
            ids.add(i);
        }
        assertThrows(IllegalArgumentException.class,
                () -> executor.elements(annotation, method, new Object[]{ids}),
                "元素数超上限必须拒绝整次调用");
    }

    /**
     * 非集合入参直接拒绝（聚合只支持 Collection / 数组）。
     */
    @Test
    void aggregateRejectsScalarParam() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findOneById", Long.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        assertThrows(IllegalArgumentException.class,
                () -> executor.elements(annotation, method, new Object[]{1L}),
                "标量入参不得走聚合");
    }

    /**
     * 部分失败不容错：任一 target 失败整次失败。
     */
    @Test
    void aggregateStrictFailurePropagates() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findByIdsStrict", Collection.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L)});
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> executor.aggregate(annotation, method, elements),
                "partialFailureTolerant=false 时单个 target 失败必须整次失败");
        assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("下游不可用"),
                "失败原因应透出，实际 " + thrown.getMessage());
    }

    /**
     * 部分失败容错：容错注解下坏 target 被跳过，其余正常返回（与上例同方法、仅容错位不同）。
     */
    @Test
    void aggregateTolerantSkipsBrokenTarget() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findByIdsTolerant", Collection.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        assertTrue(annotation.partialFailureTolerant(), "容错用例注解必须声明容错");
        List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L, 2L)});
        Object merged = executor.aggregate(annotation, method, elements);
        assertEquals(List.of("profile:1", "profile:2"), merged,
                "容错时坏 target 应被跳过只剩好 target 结果，实际 " + merged);
        assertFalse(merged.toString().contains("order"), "坏 target 的 order 结果不应出现");
    }

    /**
     * 失败明细可见：aggregateWithReport 带回被跳过 target 的类名与原因。
     */
    @Test
    void aggregateWithReportListsFailures() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        Method method = UserFacade.class.getMethod("findByIdsTolerant", Collection.class);
        ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
        List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L, 2L)});
        com.chua.starter.common.support.api.aggregate.AggregateResult report =
                executor.aggregateWithReport(annotation, method, elements);
        assertEquals(List.of("profile:1", "profile:2"), report.value(),
                "带报告的合并值应与普通 aggregate 一致，实际 " + report.value());
        assertTrue(report.hasFailures(), "容错跳过后报告必须带失败明细");
        assertEquals(1, report.failures().size(), "应恰好记一个失败 target，实际 " + report.failures());
        assertTrue(report.failures().get(0).contains("BrokenTarget"),
                "失败明细应点名 target 类，实际 " + report.failures());
        assertTrue(report.failures().get(0).contains("下游不可用"),
                "失败明细应带原因，实际 " + report.failures());
    }

    /**
     * 并行转发结果与串行一致（合并去重保序不依赖执行顺序之外的完成时序）。
     */
    @Test
    void aggregateParallelMerges() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        try {
            Method method = UserFacade.class.getMethod("findByIdsParallel", Collection.class);
            ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
            List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L, 2L)});
            Object merged = executor.aggregate(annotation, method, elements);
            assertEquals(List.of("profile:1", "profile:2", "order:1", "order:2"), merged,
                    "并行合并应与串行一致（按 target 声明序归并），实际 " + merged);
        } finally {
            executor.close();
        }
    }

    /**
     * 策略模块热更：全部键即刻生效（enable 由执行门面每调用实时读取，
     * parallelThreads 变更时执行器换池）。
     */
    @Test
    void aggregatePolicyModuleHotUpdates() {
        AggregatePolicyModule module = new AggregatePolicyModule(properties);
        PolicyApplyResult result = module.apply("save", Map.of(
                "maxElementsPerCall", 50,
                "parallel", true,
                "parallelThreads", 2,
                "enable", false));
        assertTrue(result.applied());
        assertFalse(result.requiresRestart(), "enable/parallelThreads 已改为热更，不应再要求重启");
        assertEquals(50, properties.getMaxElementsPerCall());
        assertTrue(properties.isParallel());
        assertEquals(2, properties.getParallelThreads(), "并行线程数必须写回运行时对象");
        assertFalse(properties.isEnable(), "enable 是热更项，改值必须直接生效");
    }

    /**
     * 并行池在 {@code parallelThreads} 变化后换池（旧池关闭、新池按新线程数），
     * 下一次聚合调用即用新配置。
     */
    @Test
    void aggregateParallelThreadsRebuildsPool() throws Exception {
        AggregateExecutor executor = new AggregateExecutor(properties, beans::get);
        try {
            Method method = UserFacade.class.getMethod("findByIdsParallel", Collection.class);
            ApiAggregate annotation = method.getAnnotation(ApiAggregate.class);
            List<Object> elements = executor.elements(annotation, method, new Object[]{List.of(1L, 2L)});
            assertEquals(List.of("profile:1", "profile:2", "order:1", "order:2"),
                    executor.aggregate(annotation, method, elements));
            properties.setParallelThreads(3);
            // 换池后仍能正确合并（旧池被 shutdown，新池按 3 线程重建）
            assertEquals(List.of("profile:1", "profile:2", "order:1", "order:2"),
                    executor.aggregate(annotation, method, elements),
                    "并行线程数变化后必须换池且结果保持一致");
        } finally {
            executor.close();
        }
    }

    /**
     * 自动配置集成：真实 Spring 上下文里 PolicyAutoConfiguration 收集到的
     * PolicyModule（含本模块与外部假模块）全部注册进 PolicyCenter 台账，
     * 且启动加载逐个应用（外部模块的 apply 被调用一次）。
     */
    @Test
    void policyAutoConfigurationCollectsExternalModules() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            // 预置假外部策略模块与 CorsPolicyModule/GrayPolicyModule 所需属性 Bean
            // （PolicyAutoConfiguration 直接以参数注入它们，脱离宿主时须自备）
            FakeExternalModule fake = new FakeExternalModule();
            context.getBeanFactory().registerSingleton("fakeExternalPolicyModule", fake);
            context.getBeanFactory().registerSingleton("apiCorsProperties",
                    new com.chua.starter.common.support.api.cors.ApiCorsProperties());
            context.getBeanFactory().registerSingleton("apiProperties",
                    new com.chua.starter.common.support.api.properties.ApiProperties());
            context.register(PolicyAutoConfiguration.class);
            context.refresh();

            PolicyCenter center = context.getBean(PolicyCenter.class);
            assertTrue(center.modules().containsKey("fake-external"),
                    "外部 PolicyModule 必须被自动配置收集进台账，实际 " + center.modules().keySet());
            assertTrue(center.modules().containsKey("aggregate"),
                    "aggregate 模块必须由 PolicyAutoConfiguration 装配，实际 " + center.modules().keySet());
            assertTrue(center.modules().containsKey("gray"),
                    "gray 模块必须由 PolicyAutoConfiguration 装配，实际 " + center.modules().keySet());
            assertEquals(1, fake.applyCalls, "启动加载必须逐模块应用一次");
            assertTrue(context.getBeansOfType(com.chua.starter.common.support.api.aggregate.ApiAggregateAdvisor.class)
                    .size() == 1, "聚合 Advisor 必须装配恰好一个");
        }
    }

    /** 只被自动配置集成用例使用的假外部模块（真实实现 PolicyModule 契约）。 */
    static class FakeExternalModule implements PolicyModule {
        int applyCalls;

        @Override
        public String name() {
            return "fake-external";
        }

        @Override
        public String displayName() {
            return "假外部模块";
        }

        @Override
        public List<String> keys() {
            return List.of("enabled");
        }

        @Override
        public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
            applyCalls++;
            return new PolicyApplyResult(name(), true, false, "ok");
        }
    }
}
