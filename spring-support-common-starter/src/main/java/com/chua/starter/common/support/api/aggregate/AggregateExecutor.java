package com.chua.starter.common.support.api.aggregate;

import com.chua.common.support.reflection.ReflectUtils;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.common.support.api.annotations.ApiAggregate;
import com.chua.starter.common.support.api.policy.AggregateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * 接口聚合执行门面：批量入参转发与结果合并的唯一实现。
 *
 * <p>职责只有三件：① 入参形态与上限校验（恰好一个集合/数组参数，超限拒绝）；
 * ② 按序（或并行）把全部元素转发给每个 target 的同名单元素方法；
 * ③ 列表合并去重保序 + 部分失败容错。业务规则不在这里实现：
 * target 找不到、同签名单元素方法不存在都如实抛错，不静默吞。</p>
 *
 * <p>本类不依赖 Spring 容器：target 解析由 {@link TargetResolver} 注入。
 * Advisor 负责容器取 Bean，门户测试直接给内存 resolver，同一套逻辑两处复用。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class AggregateExecutor {

    private static final Logger log = LoggerFactory.getLogger(AggregateExecutor.class);

    /**
     * 目标解析器：按 Bean 名取实例；未装配返回 null（由执行门面如实报错）。
     */
    @FunctionalInterface
    public interface TargetResolver {
        Object resolve(String beanName);
    }

    private final AggregateProperties properties;
    private final TargetResolver resolver;
    private volatile ExecutorService pool;

    /**
     * 当前池的线程数（策略中心改 {@code parallelThreads} 后据此换池）。
     */
    private volatile int poolThreads;

    /**
     * 构造。
     *
     * @param properties 聚合配置
     * @param resolver   目标解析器（容器装配时由 Advisor 注入）
     */
    public AggregateExecutor(AggregateProperties properties, TargetResolver resolver) {
        this.properties = properties == null ? new AggregateProperties() : properties;
        this.resolver = resolver;
    }

    /**
     * 是否启用聚合（{@code plugin.policy.aggregate.enable}）。
     *
     * @return 启用返回 true
     */
    public boolean enabled() {
        return properties.isEnable();
    }

    /**
     * 从被标方法的第一个参数中取出元素列表并做上限校验。
     *
     * <p>参数必须是 {@link Collection} 或数组；空参（null/空集合）
     * 在注解 {@code emptyReturnsEmpty=true} 时短路返回空列表，
     * 不进 target。超限直接抛 {@link IllegalArgumentException} 拒绝整次调用。</p>
     *
     * @param annotation 被标方法的聚合注解
     * @param method     被标方法（取参数类型做形态校验）
     * @param arguments  实参数组
     * @return 元素列表（已去 null、保序）；空短路时返回空列表
     */
    public List<Object> elements(ApiAggregate annotation, Method method, Object[] arguments) {
        if (method.getParameterCount() != 1) {
            throw new IllegalArgumentException(
                    "@ApiAggregate 只支持恰好一个集合入参的方法: " + method);
        }
        Class<?> paramType = method.getParameterTypes()[0];
        Object arg = arguments == null || arguments.length == 0 ? null : arguments[0];
        List<Object> elements = toElementList(arg, paramType, method);
        int limit = effectiveMaxElements(annotation);
        if (elements.size() > limit) {
            throw new IllegalArgumentException(
                    "聚合入参元素数 " + elements.size() + " 超过上限 " + limit
                            + "（" + aggregateName(annotation, method) + "），拒绝整次调用");
        }
        return elements;
    }

    /**
     * 按序/并行转发给全部 target 并合并结果。
     *
     * <p>单元素转发签名：target 上必须有同名、参数为元素类型（或其超类）的方法。
     * 返回集合/数组时合并去重保序；单 target 且返回值非集合时原样透传；
     * 多 target 返回值非集合只取第一个非空结果（并告警）。</p>
     *
     * @param annotation 被标方法的聚合注解
     * @param method     被标方法（取方法名与返回类型）
     * @param elements   已校验的元素列表
     * @return 合并后的结果（集合类返回 {@link List}，或单值透传结果）
     */
    public Object aggregate(ApiAggregate annotation, Method method, List<Object> elements) {
        List<String> targets = effectiveTargets(annotation);
        if (CollectionUtils.isEmpty(targets)) {
            throw new IllegalStateException(
                    "聚合未配置 target（注解 targets 与 plugin.policy.aggregate.default-targets 均为空）: "
                            + method);
        }
        List<Object> beans = new ArrayList<>(targets.size());
        for (String name : targets) {
            Object bean = resolver == null ? null : resolver.resolve(name);
            if (bean == null) {
                throw new IllegalStateException(
                        "聚合 target Bean 未找到: " + name + "（" + aggregateName(annotation, method) + "）");
            }
            beans.add(bean);
        }
        boolean tolerant = annotation == null
                ? properties.isPartialFailureTolerant()
                : annotation.partialFailureTolerant();
        // 注解 parallel 默认 false 表示「沿用全局」，注解 true 覆盖全局。
        boolean parallel = (annotation != null && annotation.parallel()) || properties.isParallel();
        parallel = beans.size() > 1 && parallel;

        List<String> failures = new ArrayList<>();
        List<Object> rawResults = parallel
                ? invokeParallel(beans, method, elements, tolerant, annotation, failures)
                : invokeSequential(beans, method, elements, tolerant, annotation, failures);
        return merge(rawResults, annotation, method);
    }

    /**
     * 聚合转发（含部分失败明细）：与 {@link #aggregate} 同口径，
     * 额外把容错模式下每个被跳过的 target 记进 {@link AggregateResult#failures}。
     *
     * @param annotation 被标方法的聚合注解
     * @param method     被标方法
     * @param elements   已校验的元素列表
     * @return 合并值 + 失败明细
     */
    public AggregateResult aggregateWithReport(ApiAggregate annotation, Method method,
                                               List<Object> elements) {
        List<String> targets = effectiveTargets(annotation);
        if (CollectionUtils.isEmpty(targets)) {
            throw new IllegalStateException(
                    "聚合未配置 target（注解 targets 与 plugin.policy.aggregate.default-targets 均为空）: "
                            + method);
        }
        List<Object> beans = new ArrayList<>(targets.size());
        for (String name : targets) {
            Object bean = resolver == null ? null : resolver.resolve(name);
            if (bean == null) {
                throw new IllegalStateException(
                        "聚合 target Bean 未找到: " + name + "（" + aggregateName(annotation, method) + "）");
            }
            beans.add(bean);
        }
        boolean tolerant = annotation == null
                ? properties.isPartialFailureTolerant()
                : annotation.partialFailureTolerant();
        boolean parallel = (annotation != null && annotation.parallel()) || properties.isParallel();
        parallel = beans.size() > 1 && parallel;
        List<String> failures = new ArrayList<>();
        List<Object> rawResults = parallel
                ? invokeParallel(beans, method, elements, tolerant, annotation, failures)
                : invokeSequential(beans, method, elements, tolerant, annotation, failures);
        return new AggregateResult(merge(rawResults, annotation, method), failures);
    }

    /**
     * 串行转发：逐 target 调同名方法，逐元素收集返回值。
     * 容错跳过的失败明细追加进 {@code failures}（供 {@link #aggregateWithReport}）。
     */
    private List<Object> invokeSequential(List<Object> beans, Method method,
                                          List<Object> elements, boolean tolerant,
                                          ApiAggregate annotation) {
        return invokeSequential(beans, method, elements, tolerant, annotation, null);
    }

    private List<Object> invokeSequential(List<Object> beans, Method method,
                                          List<Object> elements, boolean tolerant,
                                          ApiAggregate annotation, List<String> failures) {
        List<Object> results = new ArrayList<>();
        for (Object bean : beans) {
            try {
                results.add(callSingle(bean, method, elements));
            } catch (RuntimeException e) {
                handleFailure(e, bean, method, tolerant, annotation, failures);
            }
        }
        return results;
    }

    /**
     * 并行转发：每个 target 一个任务，单任务超时按配置。
     * 失败处理与串行一致（容错则记日志继续，不容错整批抛第一个失败）。
     */
    private List<Object> invokeParallel(List<Object> beans, Method method,
                                        List<Object> elements, boolean tolerant,
                                        ApiAggregate annotation) {
        return invokeParallel(beans, method, elements, tolerant, annotation, null);
    }

    private List<Object> invokeParallel(List<Object> beans, Method method,
                                        List<Object> elements, boolean tolerant,
                                        ApiAggregate annotation, List<String> failures) {
        ExecutorService executor = pool();
        List<Future<Object>> futures = new ArrayList<>(beans.size());
        for (Object bean : beans) {
            futures.add(executor.submit(() -> callSingle(bean, method, elements)));
        }
        List<Object> results = new ArrayList<>(beans.size());
        long timeout = Math.max(1L, properties.getTargetTimeoutMillis());
        for (int i = 0; i < futures.size(); i++) {
            Object bean = beans.get(i);
            try {
                results.add(futures.get(i).get(timeout, TimeUnit.MILLISECONDS));
            } catch (TimeoutException e) {
                futures.get(i).cancel(true);
                handleFailure(new IllegalStateException(
                        "聚合 target 调用超时(" + timeout + "ms): " + bean.getClass().getName()),
                        bean, method, tolerant, annotation, failures);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (!tolerant) {
                    throw new IllegalStateException("聚合被中断: " + method, e);
                }
                log.warn("[aggregate] 聚合被中断，跳过 target {}: {}", bean.getClass().getName(), e.getMessage());
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                handleFailure(cause instanceof RuntimeException re ? re
                                : new IllegalStateException(cause.getMessage(), cause),
                        bean, method, tolerant, annotation, failures);
            }
        }
        return results;
    }

    /**
     * 调单个 target 的单元素方法，并把返回值拍平进结果列表：
     * 单元素方法返回集合则展开、返回单值则收一条。
     * 元素类型取元素实际类；方法定位走 ReflectUtils，不直调 setAccessible。
     * 调用走 {@link ReflectUtils#invokeProxy}（解包 InvocationTargetException 原样抛），
     * 不走吞异常返 null 的 {@code invoke}——否则单个 target 失败会被当成空结果静默跳过，
     * {@code partialFailureTolerant=false} 时也无从整批失败。
     */
    private List<Object> callSingle(Object bean, Method aggregateMethod, List<Object> elements) {
        String methodName = aggregateMethod.getName();
        List<Object> values = new ArrayList<>(elements.size());
        for (Object element : elements) {
            Class<?> elementType = element == null ? Object.class : element.getClass();
            Method single = findSingleMethod(bean.getClass(), methodName, elementType);
            if (single == null) {
                throw new IllegalStateException(
                        "聚合 target 缺同名单元素方法: " + bean.getClass().getName() + "." + methodName
                                + "(" + elementType.getSimpleName() + ")");
            }
            Object value;
            try {
                value = ReflectUtils.invokeProxy(bean, single, new Object[]{element});
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(
                        "聚合 target 调用失败: " + bean.getClass().getName() + "." + methodName, e);
            }
            values.addAll(flattenResult(value));
        }
        return values;
    }

    /**
     * 按元素类型找单元素方法：先精确匹配，再按「参数类型可赋值」退化匹配。
     * 返回类型不参与匹配（单元素方法与批量方法签名只差参数集合），
     * 否则 {@code List<X>} 批量与 {@code X} 单查会互相找不到。
     */
    private static Method findSingleMethod(Class<?> clazz, String methodName, Class<?> elementType) {
        Method exact = ReflectUtils.findMethod(clazz, methodName, elementType);
        if (exact != null) {
            return exact;
        }
        exact = ReflectUtils.findDeclaredMethod(clazz, methodName, elementType);
        if (exact != null) {
            return exact;
        }
        for (Method candidate : clazz.getMethods()) {
            if (candidate.getName().equals(methodName) && candidate.getParameterCount() == 1
                    && candidate.getParameterTypes()[0].isAssignableFrom(elementType)) {
                return candidate;
            }
        }
        for (Method candidate : clazz.getDeclaredMethods()) {
            if (candidate.getName().equals(methodName) && candidate.getParameterCount() == 1
                    && candidate.getParameterTypes()[0].isAssignableFrom(elementType)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * 合并各 target 返回值：每个 target 已拍平为元素列表，拼起来去重保序；
     * 仅当被标方法返回类型非集合（单值聚合）且只有一个 target 时透传第一条。
     */
    private Object merge(List<Object> rawResults, ApiAggregate annotation, Method method) {
        boolean collectionReturn = Collection.class.isAssignableFrom(method.getReturnType())
                || method.getReturnType().isArray();
        if (!collectionReturn && rawResults.size() == 1) {
            List<Object> first = flattenResult(rawResults.get(0));
            return first.isEmpty() ? null : first.get(0);
        }
        LinkedHashMap<Object, Object> merged = new LinkedHashMap<>();
        for (Object raw : rawResults) {
            for (Object item : flattenResult(raw)) {
                Object dedupKey = dedupKey(item, annotation);
                merged.putIfAbsent(dedupKey, item);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static boolean isCollectionLike(Object value) {
        return value instanceof Collection<?> || value != null && value.getClass().isArray();
    }

    private static List<Object> flattenResult(Object raw) {
        List<Object> items = new ArrayList<>();
        if (raw == null) {
            return items;
        }
        if (raw instanceof Collection<?> collection) {
            items.addAll(collection);
        } else if (raw.getClass().isArray()) {
            int length = Array.getLength(raw);
            for (int i = 0; i < length; i++) {
                items.add(Array.get(raw, i));
            }
        } else {
            items.add(raw);
        }
        return items;
    }

    /**
     * 去重键：注解 key 非空且元素有对应 getter 时用属性值，
     * 否则用元素本身。
     */
    private static Object dedupKey(Object item, ApiAggregate annotation) {
        if (item == null || annotation == null || StringUtils.isBlank(annotation.key())) {
            return item;
        }
        Object value = readKey(item, annotation.key());
        return value == null ? item : value;
    }

    private static Object readKey(Object bean, String key) {
        try {
            String getter = "get" + Character.toUpperCase(key.charAt(0)) + key.substring(1);
            String isser = "is" + Character.toUpperCase(key.charAt(0)) + key.substring(1);
            Object value = ReflectUtils.invoke(bean, getter, Object.class);
            if (value != null) {
                return value;
            }
            value = ReflectUtils.invoke(bean, isser, Object.class);
            if (value != null) {
                return value;
            }
            return ReflectUtils.invoke(bean, key, Object.class);
        } catch (RuntimeException ignored) {
            // 读不到 key 回落元素本身，不因此让整批失败
            return null;
        }
    }

    private void handleFailure(RuntimeException e, Object bean, Method method,
                               boolean tolerant, ApiAggregate annotation) {
        handleFailure(e, bean, method, tolerant, annotation, null);
    }

    private void handleFailure(RuntimeException e, Object bean, Method method,
                               boolean tolerant, ApiAggregate annotation, List<String> failures) {
        if (!tolerant) {
            throw e;
        }
        log.warn("[aggregate] target {} 调用失败已跳过（{}）: {}",
                bean.getClass().getName(), aggregateName(annotation, method), e.getMessage());
        if (failures != null) {
            failures.add(bean.getClass().getName() + ": " + e.getMessage());
        }
    }

    private List<Object> toElementList(Object arg, Class<?> paramType, Method method) {
        if (arg == null) {
            return new ArrayList<>();
        }
        if (arg instanceof Collection<?> collection) {
            List<Object> elements = new ArrayList<>(collection.size());
            for (Object element : collection) {
                if (element != null) {
                    elements.add(element);
                }
            }
            return elements;
        }
        if (paramType.isArray()) {
            int length = Array.getLength(arg);
            List<Object> elements = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                Object element = Array.get(arg, i);
                if (element != null) {
                    elements.add(element);
                }
            }
            return elements;
        }
        throw new IllegalArgumentException(
                "@ApiAggregate 只支持 Collection / 数组入参，实际参数类型: " + paramType.getName()
                        + "（" + method + "）");
    }

    private int effectiveMaxElements(ApiAggregate annotation) {
        if (annotation != null && annotation.maxElements() > 0) {
            return annotation.maxElements();
        }
        return Math.max(1, properties.getMaxElementsPerCall());
    }

    private List<String> effectiveTargets(ApiAggregate annotation) {
        if (annotation != null && annotation.targets().length > 0) {
            return List.of(annotation.targets());
        }
        return properties.getDefaultTargets() == null ? List.of() : properties.getDefaultTargets();
    }

    private static String aggregateName(ApiAggregate annotation, Method method) {
        if (annotation != null && StringUtils.isNotBlank(annotation.value())) {
            return annotation.value();
        }
        return method.getDeclaringClass().getSimpleName() + "." + method.getName();
    }

    private ExecutorService pool() {
        int threads = Math.min(32, Math.max(1, properties.getParallelThreads()));
        ExecutorService current = pool;
        if (current != null && !current.isShutdown() && threads == poolThreads) {
            return current;
        }
        synchronized (this) {
            int wanted = Math.min(32, Math.max(1, properties.getParallelThreads()));
            if (pool == null || pool.isShutdown() || wanted != poolThreads) {
                ExecutorService previous = pool;
                if (previous != null) {
                    // 线程数被策略中心改了：换池而不是继续用旧配置（next call 即生效）
                    previous.shutdown();
                }
                ThreadFactory factory = runnable -> {
                    Thread thread = new Thread(runnable, "api-aggregate");
                    thread.setDaemon(true);
                    return thread;
                };
                pool = new ThreadPoolExecutor(wanted, wanted, 0L, TimeUnit.MILLISECONDS,
                        new LinkedBlockingQueue<>(), factory);
                poolThreads = wanted;
            }
            return pool;
        }
    }

    /**
     * 关闭并行池（宿主停机 / 测试收尾时调用）。
     */
    public void close() {
        ExecutorService current = pool;
        if (current != null) {
            current.shutdownNow();
        }
    }
}
