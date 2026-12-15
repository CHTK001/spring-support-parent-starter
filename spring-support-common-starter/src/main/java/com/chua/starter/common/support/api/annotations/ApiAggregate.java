package com.chua.starter.common.support.api.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口聚合注解：标在「只接受集合入参」的 Service / Controller 方法上，
 * 由聚合 Advisor 把集合逐元素转发给注解声明的目标 Bean，各调一次同签名单元素方法后合并。
 *
 * <p>约定（批量入参转发）：
 * <ol>
 *   <li>被标方法必须恰好有一个参数，且参数类型是 {@link java.util.Collection}
 *       或数组；元素类型 {@code E} 即单元素方法的参数类型；</li>
 *   <li>每个 target Bean 上必须有与被标方法同名、参数为 {@code E}（或其超类）的方法，
 *       返回值约定为 {@link java.util.Collection} / 数组（列表合并去重保序），
 *       非集合返回值原样透传（只有一个 target 时直接返回该结果）；</li>
 *   <li>不得在 target 方法上再标 {@code @ApiAggregate}（只转发一层，防无限聚合）；
 *       Advisor 命中已聚合过的调用直接放行。</li>
 * </ol>
 *
 * <p>合并与容错全部由 {@code plugin.policy.aggregate.*}（见
 * {@code AggregateProperties}）与本注解的单次覆盖项决定：单次入参上限、
 * 并行、部分失败容错、空结果策略、去重 key。
 * 全局未启用（{@code plugin.policy.aggregate.enable=false}）时该注解不生效，
 * 方法按普通批量方法直接执行，不影响既有调用。</p>
 *
 * <p>处理阶段：方法拦截（AOP Advisor），优先级低于 {@code @Watch}。</p>
 *
 * <pre>{@code
 * @ApiAggregate(targets = {"userProxy", "orderProxy"}, key = "id")
 * public List<UserVO> findByIds(Collection<Long> ids) {
 *     // 兜底单查：聚合未装配或未启用时走这里
 *     return userProxy.findByIds(ids);
 * }
 * }</pre>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Target({ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ApiAggregate {

    /**
     * 聚合标识（台账与日志定位用，如 {@code user-by-ids}）。
     *
     * @return 聚合标识，空表示用方法名
     */
    String value() default "";

    /**
     * 目标 Bean 名列表：框架逐个按名取 Bean，调同名单元素方法后合并。
     * 为空时也可退化为「类名」——元素是 {@code beanName=类全限定名} 时按类型 + 限定名取。
     *
     * @return 目标 Bean 名
     */
    String[] targets() default {};

    /**
     * 单次入参上限（元素个数）。{@code -1} 表示沿用全局
     * {@code plugin.policy.aggregate.max-elements-per-call}（默认 200）。
     * 超限直接抛业务异常拒绝，不截断、不静默丢元素。
     *
     * @return 上限
     */
    int maxElements() default -1;

    /**
     * 是否并行调用各 target。{@code -1} 沿用全局
     * {@code plugin.policy.aggregate.parallel}；单 target 时恒串行。
     *
     * @return 并行开关（true / false / 沿用全局）
     */
    boolean parallel() default false;

    /**
     * 是否容忍部分失败：某个 target 抛异常时记录并继续聚合其余 target？
     * 默认 {@code true}（既有单查失败多为单数据源问题，不应拖垮整批）；
     * {@code false} 时任一 target 失败整次失败。
     *
     * @return 是否容错
     */
    boolean partialFailureTolerant() default true;

    /**
     * 去重 key：返回元素为对象时按该属性值去重（如 {@code "id"}）；
     * 为空时按元素本身 {@code equals/hashCode} 去重。
     * 元素无该 getter 时回落元素本身。
     *
     * @return 去重属性名
     */
    String key() default "";

    /**
     * 空入参（或全空元素）时是否直接返回空集合不等 target。
     * 默认 {@code true}：空集合短路，避免无谓下游调用。
     *
     * @return 是否空短路
     */
    boolean emptyReturnsEmpty() default true;
}
