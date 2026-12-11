package com.chua.starter.osgi.web;

import com.chua.osgi.support.FelixOsgiLauncher;
import com.chua.starter.osgi.properties.OsgiProperties;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.wiring.BundleWiring;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 把各 bundle 内的 Controller 路由合并到宿主请求链。
 *
 * <p>监听 {@link BundleEvent}：STARTED 时构建该 bundle 的 MVC 子应用并发布路由，
 * STOPPED/UPDATED/UNINSTALLED 时撤销路由并排空在途请求。宿主自己的映射器优先级最高，
 * 这里只接管 bundle 声明的路径。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
public final class OsgiRequestMappingHandlerMapping implements HandlerMapping, Ordered,
        SmartInitializingSingleton, DisposableBean, SynchronousBundleListener {

    private static final Logger log = LoggerFactory.getLogger(OsgiRequestMappingHandlerMapping.class);

    private final Object monitor = new Object();
    private final FelixOsgiLauncher launcher;
    private final ApplicationContext host;
    private final ServletContext servletContext;
    private final OsgiProperties.Web properties;
    private final Map<Long, OsgiBundleWebApplication> applications = new LinkedHashMap<>();
    private final Map<Long, String> failures = new LinkedHashMap<>();
    private final Map<Long, Object> activations = new LinkedHashMap<>();
    private RequestMappingHandlerMapping hostMapping;
    private Snapshot snapshot;
    private BundleContext bundleContext;
    private boolean stopped;

    /**
     * 构造 bundle 路由映射器。
     *
     * @param launcher       OSGi 启动器
     * @param host           宿主应用上下文
     * @param servletContext 宿主 Servlet 上下文
     * @param properties     Bundle Controller 分发配置
     */
    public OsgiRequestMappingHandlerMapping(FelixOsgiLauncher launcher,
                                            ApplicationContext host,
                                            ServletContext servletContext,
                                            OsgiProperties.Web properties) {
        this.launcher = launcher;
        this.host = host;
        this.servletContext = servletContext;
        this.properties = properties;
    }

    @Override
    public int getOrder() {
        return Integer.MIN_VALUE + 10;
    }

    @Override
    public boolean usesPathPatterns() {
        return this.hostMapping != null && this.hostMapping.usesPathPatterns();
    }

    @Override
    public void afterSingletonsInstantiated() {
        this.hostMapping = this.host.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        synchronized (this.monitor) {
            this.snapshot = buildSnapshot(this.applications);
            this.bundleContext = this.launcher.getFrameworkBundleContext();
            if (this.bundleContext == null) {
                throw new IllegalStateException("OSGi Web requires an active Felix framework");
            }
            this.bundleContext.addBundleListener(this);
            for (Bundle bundle : this.bundleContext.getBundles()) {
                if (bundle.getBundleId() == 0L || bundle.getState() != Bundle.ACTIVE) {
                    continue;
                }
                activate(bundle);
            }
        }
    }

    @Override
    public HandlerExecutionChain getHandler(HttpServletRequest request) throws Exception {
        OsgiRequestLease existing = OsgiRequestLease.find(request);
        if (existing != null) {
            return hostChain(existing.handler(), request);
        }
        synchronized (this.monitor) {
            if (this.stopped || this.snapshot == null) {
                return null;
            }
            HandlerMethod selected = this.snapshot.selector().select(request);
            if (selected == null) {
                return null;
            }
            OsgiBundleWebApplication application = this.snapshot.owners().get(selected);
            if (application == null || !application.acquire()) {
                throw new IllegalStateException("Selected OSGi Web generation is unavailable");
            }
            try {
                HandlerExecutionChain local = application.chain(request);
                if (local == null) {
                    throw new IllegalStateException("Selected bundle route no longer matches");
                }
                OsgiHandlerMethod handler = new OsgiHandlerMethod(selected);
                OsgiRequestLease lease = new OsgiRequestLease(application, local, handler);
                lease.bind(request);
                return hostChain(handler, request);
            } catch (Error | Exception failure) {
                OsgiRequestLease lease = OsgiRequestLease.find(request);
                if (lease == null) {
                    application.release();
                } else {
                    lease.release();
                }
                throw failure;
            }
        }
    }

    private HandlerExecutionChain hostChain(HandlerMethod handler, HttpServletRequest request) {
        HandlerExecutionChain chain = new HandlerExecutionChain(handler);
        chain.addInterceptor(LeaseCompletion.INSTANCE);
        HandlerInterceptor[] interceptors = this.hostMapping.getAdaptedInterceptors();
        for (HandlerInterceptor interceptor : interceptors == null ? new HandlerInterceptor[]{} : interceptors) {
            if (interceptor instanceof MappedInterceptor mapped) {
                if (!mapped.matches(request)) {
                    continue;
                }
                chain.addInterceptor(mapped.getInterceptor());
                continue;
            }
            chain.addInterceptor(interceptor);
        }
        return chain;
    }

    @Override
    public void bundleChanged(BundleEvent event) {
        Bundle bundle = event.getBundle();
        if (bundle.getBundleId() == 0L) {
            return;
        }
        switch (event.getType()) {
            case BundleEvent.STARTED -> activate(bundle);
            case BundleEvent.STOPPED, BundleEvent.UPDATED, BundleEvent.UNRESOLVED,
                 BundleEvent.STARTING, BundleEvent.UNINSTALLED -> deactivate(bundle.getBundleId());
            default -> {
            }
        }
    }

    private void activate(Bundle bundle) {
        BundleWiring wiring = bundle.adapt(BundleWiring.class);
        Object activation = new Object();
        synchronized (this.monitor) {
            if (this.stopped || this.applications.containsKey(bundle.getBundleId())
                    || this.activations.containsKey(bundle.getBundleId())) {
                return;
            }
            this.activations.put(bundle.getBundleId(), activation);
        }
        OsgiBundleWebApplication candidate = null;
        try {
            candidate = OsgiBundleWebApplication.build(bundle, this.host, this.servletContext,
                    this.properties.getMaxScanClasses());
            if (candidate == null) {
                return;
            }
            candidate.setCorsConfigurationSource(this.hostMapping.getCorsConfigurationSource());
            synchronized (this.monitor) {
                if (this.stopped
                        || bundle.getState() != Bundle.ACTIVE
                        || bundle.adapt(BundleWiring.class) != wiring
                        || this.activations.get(bundle.getBundleId()) != activation
                        || this.applications.containsKey(bundle.getBundleId())) {
                    return;
                }
                Map<Long, OsgiBundleWebApplication> next = new LinkedHashMap<>(this.applications);
                next.put(bundle.getBundleId(), candidate);
                Snapshot replacement = buildSnapshot(next);
                this.applications.put(bundle.getBundleId(), candidate);
                this.snapshot = replacement;
                this.failures.remove(bundle.getBundleId());
                log.info("[OSGi-Web] bundle {} {} registered {} routes in {} ms",
                        candidate.bundleId(), candidate.symbolicName(), candidate.routes().size(),
                        candidate.startupMillis());
                candidate = null;
            }
        } catch (Exception | LinkageError failure) {
            synchronized (this.monitor) {
                if (this.activations.get(bundle.getBundleId()) == activation) {
                    this.failures.put(bundle.getBundleId(),
                            failure.getClass().getSimpleName() + ": " + failure.getMessage());
                }
            }
            log.error("[OSGi-Web] bundle {} Web registration failed; no routes published",
                    bundle.getBundleId(), failure);
        } finally {
            synchronized (this.monitor) {
                this.activations.remove(bundle.getBundleId(), activation);
            }
            if (candidate != null) {
                candidate.close(0L);
            }
        }
    }

    private void deactivate(long bundleId) {
        OsgiBundleWebApplication retired;
        synchronized (this.monitor) {
            this.activations.remove(bundleId);
            retired = this.applications.get(bundleId);
            if (retired == null) {
                this.failures.remove(bundleId);
                return;
            }
            Map<Long, OsgiBundleWebApplication> next = new LinkedHashMap<>(this.applications);
            next.remove(bundleId);
            Snapshot replacement = buildSnapshot(next);
            retired.retire();
            this.applications.remove(bundleId);
            this.snapshot = replacement;
            this.failures.remove(bundleId);
        }
        log.info("[OSGi-Web] bundle {} routes removed; draining {} leases", bundleId, retired.inFlight());
        retired.close(this.properties.getDrainTimeoutMillis());
    }

    private Snapshot buildSnapshot(Map<Long, OsgiBundleWebApplication> units) {
        Selector selector = new Selector();
        selector.setPatternParser(this.hostMapping.getPatternParser());
        selector.setContentNegotiationManager(this.hostMapping.getContentNegotiationManager());
        selector.setApplicationContext(this.host);
        selector.afterPropertiesSet();
        Map<RequestMappingInfo, Long> routes = new LinkedHashMap<>();
        Map<HandlerMethod, OsgiBundleWebApplication> owners = new LinkedHashMap<>();
        for (OsgiBundleWebApplication application : units.values()) {
            application.handlers().forEach((route, method) -> {
                Long previous = routes.putIfAbsent(route, application.bundleId());
                if (previous != null) {
                    throw new IllegalStateException("OSGi route conflict between bundles " + previous
                            + " and " + application.bundleId() + ": " + route);
                }
                HandlerMethod resolved = method.createWithResolvedBean();
                selector.registerMapping(route, resolved.getBean(), resolved.getMethod());
                selector.routeOwners.put(route, application.bundleId());
                owners.put(resolved, application);
            });
        }
        return new Snapshot(selector, Map.copyOf(owners));
    }

    /**
     * 每个 bundle 当前注册的 Controller Bean。
     *
     * @return bundleId 到 Bean 映射的只读快照
     */
    public Map<Long, Map<String, Object>> getControllerMaps() {
        synchronized (this.monitor) {
            Map<Long, Map<String, Object>> result = new LinkedHashMap<>();
            this.applications.forEach((id, application) -> result.put(id, application.controllers()));
            return Map.copyOf(result);
        }
    }

    /**
     * 注册失败的 bundle 与原因。
     *
     * @return bundleId 到失败原因的只读快照
     */
    public Map<Long, String> getFailures() {
        synchronized (this.monitor) {
            return Map.copyOf(this.failures);
        }
    }

    @Override
    public void destroy() {
        ArrayList<OsgiBundleWebApplication> retired;
        synchronized (this.monitor) {
            this.stopped = true;
            if (this.bundleContext != null) {
                this.bundleContext.removeBundleListener(this);
                this.bundleContext = null;
            }
            retired = new ArrayList<>(this.applications.values());
            retired.forEach(OsgiBundleWebApplication::retire);
            this.applications.clear();
            this.activations.clear();
            this.failures.clear();
            this.snapshot = null;
        }
        retired.forEach(application -> application.close(this.properties.getDrainTimeoutMillis()));
    }

    private record Snapshot(Selector selector, Map<HandlerMethod, OsgiBundleWebApplication> owners) {
    }

    private static final class Selector extends RequestMappingHandlerMapping {

        private final Map<RequestMappingInfo, Long> routeOwners = new LinkedHashMap<>();

        private Selector() {
        }

        @Override
        protected void initHandlerMethods() {
        }

        @Override
        protected CorsConfiguration initCorsConfiguration(Object handler, Method method, RequestMappingInfo mapping) {
            return null;
        }

        @Override
        protected HandlerMethod handleNoMatch(Set<RequestMappingInfo> routes, String path, HttpServletRequest request) {
            return null;
        }

        @Override
        protected HandlerMethod lookupHandlerMethod(String path, HttpServletRequest request) throws Exception {
            if (CorsUtils.isPreFlightRequest(request)) {
                Long owner = null;
                for (Map.Entry<RequestMappingInfo, Long> route : this.routeOwners.entrySet()) {
                    if (this.getMatchingMapping(route.getKey(), request) == null) {
                        continue;
                    }
                    if (owner != null && !owner.equals(route.getValue())) {
                        throw new IllegalStateException("Ambiguous OSGi preflight between bundles " + owner
                                + " and " + route.getValue() + ": " + path);
                    }
                    owner = route.getValue();
                }
            }
            return super.lookupHandlerMethod(path, request);
        }

        private HandlerMethod select(HttpServletRequest request) throws Exception {
            return super.getHandlerInternal(request);
        }
    }

    /**
     * 请求完成（含异步并发处理开始）时归还租约。
     */
    private enum LeaseCompletion implements AsyncHandlerInterceptor {

        INSTANCE;

        @Override
        public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                    Exception exception) {
            complete(request);
        }

        @Override
        public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response,
                                                   Object handler) {
            complete(request);
        }

        private static void complete(HttpServletRequest request) {
            OsgiRequestLease lease = OsgiRequestLease.find(request);
            if (lease != null) {
                lease.afterDispatch(request);
            }
        }
    }
}
