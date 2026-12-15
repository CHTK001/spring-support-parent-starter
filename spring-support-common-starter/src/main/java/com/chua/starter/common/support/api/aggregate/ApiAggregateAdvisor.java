package com.chua.starter.common.support.api.aggregate;

import com.chua.starter.common.support.api.annotations.ApiAggregate;
import com.chua.starter.common.support.api.policy.AggregateProperties;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.support.StaticMethodMatcherPointcutAdvisor;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;

/**
 * {@code @ApiAggregate} 切面顾问：方法级拦截，命中聚合注解时把集合入参
 * 逐元素转发给各 target Bean 的同名单元素方法并合并（见 {@link AggregateExecutor}）。
 *
 * <p>与 {@code @Watch} 的 {@code WatchPointcutAdvisor} 同构（静态方法匹配 +
 * 单 advice），但只管聚合一层：转发调用的是 target 上的单元素方法，
 * target 上再标 {@code @ApiAggregate} 不会二次聚合（命中已聚合标记直接放行）。
 * 未启用（{@code plugin.policy.aggregate.enable=false}）时直接放行原方法。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class ApiAggregateAdvisor extends StaticMethodMatcherPointcutAdvisor
        implements ApplicationContextAware, InitializingBean {

    private transient ApplicationContext applicationContext;
    private transient AggregateExecutor executor;

    /**
     * 构造（无参：与 WatchPointcutAdvisor 同构，target 解析走容器）。
     */
    public ApiAggregateAdvisor() {
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    /**
     * 装配聚合执行门面（容器就绪时由配置类注入；测试可直接设置）。
     *
     * @param executor 聚合执行门面
     */
    public void setExecutor(AggregateExecutor executor) {
        this.executor = executor;
    }

    /**
     * 聚合执行门面（惰性构造：容器在场时用容器解析 target）。
     *
     * @return 执行门面
     */
    public AggregateExecutor executor() {
        if (executor == null) {
            AggregateProperties properties = new AggregateProperties();
            if (applicationContext != null) {
                AggregateProperties bean = applicationContext.getBeanProvider(AggregateProperties.class)
                        .getIfAvailable();
                if (bean != null) {
                    properties = bean;
                }
            }
            ApplicationContext context = applicationContext;
            executor = new AggregateExecutor(properties, name -> {
                if (context == null) {
                    return null;
                }
                try {
                    return context.getBean(name);
                } catch (BeansException e) {
                    return null;
                }
            });
        }
        return executor;
    }

    @Override
    public boolean matches(Method method, Class<?> targetClass) {
        if (Proxy.isProxyClass(targetClass)) {
            return false;
        }
        return AnnotatedElementUtils.hasAnnotation(method, ApiAggregate.class);
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        setAdvice(new MethodInterceptor() {
            @Override
            public Object invoke(MethodInvocation invocation) throws Throwable {
                AggregateExecutor gate = executor();
                if (!gate.enabled()) {
                    return invocation.proceed();
                }
                Method method = invocation.getMethod();
                ApiAggregate annotation = AnnotatedElementUtils.findMergedAnnotation(method, ApiAggregate.class);
                if (annotation == null) {
                    return invocation.proceed();
                }
                // 已在聚合链路内（target 方法再次命中）直接放行，防止二次聚合
                if (Boolean.TRUE.equals(invocation.getThis())) {
                    return invocation.proceed();
                }
                List<Object> elements = gate.elements(annotation, method, invocation.getArguments());
                if (elements.isEmpty() && annotation.emptyReturnsEmpty()) {
                    return emptyResult(method);
                }
                return gate.aggregate(annotation, method, elements);
            }
        });
    }

    private static Object emptyResult(Method method) {
        Class<?> returnType = method.getReturnType();
        if (Collection.class.isAssignableFrom(returnType) || returnType.isArray()) {
            return new java.util.ArrayList<>();
        }
        return null;
    }
}
