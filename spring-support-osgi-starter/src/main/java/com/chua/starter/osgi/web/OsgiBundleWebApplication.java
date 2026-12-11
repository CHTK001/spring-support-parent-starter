package com.chua.starter.osgi.web;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.osgi.framework.Bundle;
import org.osgi.framework.wiring.BundleWiring;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.core.type.ClassMetadata;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerAdapter;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.DelegatingWebMvcConfiguration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * 单个 bundle 的 MVC 子应用：独立子容器 + 路由器 + 请求租约计数。
 *
 * <p>每个 ACTIVE 的 bundle 各建一份；bundle 停止/更新时先停止接收新请求（retire），
 * 等在途请求归还租约后再销毁子容器，避免请求执行中途类加载器被卸载。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
public final class OsgiBundleWebApplication {

    private static final Logger log = LoggerFactory.getLogger(OsgiBundleWebApplication.class);

    private final long bundleId;
    private final String symbolicName;
    private final String version;
    private final ClassLoader classLoader;
    private final AnnotationConfigWebApplicationContext context;
    private final RequestMappingHandlerMapping mapping;
    private final DispatcherServlet servlet;
    private final long startupMillis;
    private final Object lifecycle = new Object();
    private boolean accepting = true;
    private boolean closed;
    private int inFlight;

    private OsgiBundleWebApplication(Bundle bundle,
                                     ClassLoader loader,
                                     AnnotationConfigWebApplicationContext context,
                                     RequestMappingHandlerMapping mapping,
                                     DispatcherServlet servlet,
                                     long elapsed) {
        this.bundleId = bundle.getBundleId();
        this.symbolicName = String.valueOf(bundle.getSymbolicName());
        this.version = String.valueOf(bundle.getVersion());
        this.classLoader = loader;
        this.context = context;
        this.mapping = mapping;
        this.servlet = servlet;
        this.startupMillis = elapsed;
    }

    /**
     * 为 bundle 构建 MVC 子应用。
     *
     * @param bundle        目标 bundle
     * @param parent        宿主应用上下文
     * @param servletContext 宿主 Servlet 上下文
     * @param maxScan       每个 bundle 最多检查的 class 数
     * @return 子应用；bundle 声明关闭 Web 或没有 Controller 时返回 null
     * @throws Exception 子容器装配失败
     */
    public static OsgiBundleWebApplication build(Bundle bundle,
                                                 ApplicationContext parent,
                                                 ServletContext servletContext,
                                                 int maxScan) throws Exception {
        if ("false".equalsIgnoreCase(String.valueOf(bundle.getHeaders().get("Osgi-Web-Enabled")))) {
            return null;
        }
        BundleWiring wiring = bundle.adapt(BundleWiring.class);
        if (wiring == null) {
            throw new IllegalStateException("Bundle wiring unavailable: " + bundle.getBundleId());
        }
        long started = System.nanoTime();
        ClassLoader loader = wiring.getClassLoader();
        try (OsgiClassLoaderScope ignored = new OsgiClassLoaderScope(loader)) {
            List<Class<?>> candidates = scan(bundle, wiring, maxScan);
            if (candidates.isEmpty()) {
                return null;
            }
            AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
            context.setId("osgi-web:" + bundle.getBundleId() + ":" + bundle.getLastModified());
            context.setParent(parent);
            context.setClassLoader(loader);
            context.setServletContext(servletContext);
            PinnedDispatcherServlet servlet = new PinnedDispatcherServlet(context);
            servlet.setPublishContext(false);
            servlet.setPublishEvents(false);
            servlet.setDetectAllHandlerMappings(false);
            servlet.setDetectAllHandlerAdapters(false);
            servlet.setDetectAllHandlerExceptionResolvers(false);
            servlet.setDetectAllViewResolvers(false);
            try {
                context.register(BundleMvcConfiguration.class);
                context.register(candidates.toArray(Class<?>[]::new));
                context.addBeanFactoryPostProcessor(factory -> {
                    factory.registerAlias("requestMappingHandlerMapping", "handlerMapping");
                    factory.registerAlias("mvcViewResolver", "viewResolver");
                });
                context.refresh();
                RequestMappingHandlerMapping mapping = context.getBean("requestMappingHandlerMapping",
                        RequestMappingHandlerMapping.class);
                List<HandlerAdapter> adapters = new ArrayList<>(context.getBeansOfType(HandlerAdapter.class).values());
                AnnotationAwareOrderComparator.sort(adapters);
                context.getBeanFactory().registerSingleton("handlerAdapter", new LocalHandlerAdapter(adapters));
                servlet.init(new BundleServletConfig("osgi-web-" + bundle.getBundleId(), servletContext));
                if (mapping.getHandlerMethods().isEmpty()) {
                    servlet.destroy();
                    context.close();
                    return null;
                }
                return new OsgiBundleWebApplication(bundle, loader, context, mapping, servlet,
                        (System.nanoTime() - started) / 1_000_000L);
            } catch (Exception | LinkageError failure) {
                try {
                    servlet.destroy();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                try {
                    context.close();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }
    }

    private static List<Class<?>> scan(Bundle bundle, BundleWiring wiring, int maxScan) throws Exception {
        Collection<String> resources = wiring.listResources("/", "*.class", 3);
        if (resources == null) {
            return List.of();
        }
        if (maxScan < 1 || resources.size() > maxScan) {
            throw new IllegalStateException("Bundle " + bundle.getBundleId()
                    + " exceeds Web class scan limit: " + resources.size() + "/" + maxScan);
        }
        SimpleMetadataReaderFactory readers = new SimpleMetadataReaderFactory(wiring.getClassLoader());
        AnnotationTypeFilter component = new AnnotationTypeFilter(Component.class);
        AnnotationTypeFilter controller = new AnnotationTypeFilter(Controller.class);
        List<String> names = new ArrayList<>();
        boolean hasController = false;
        for (String resource : new TreeSet<>(resources)) {
            if (resource.startsWith("META-INF/") || resource.endsWith("module-info.class")
                    || resource.endsWith("package-info.class")) {
                continue;
            }
            URL url = bundle.getResource(resource);
            if (url == null) {
                throw new IllegalStateException("Missing local bundle class: " + resource);
            }
            MetadataReader reader = readers.getMetadataReader(new UrlResource(url));
            ClassMetadata metadata = reader.getClassMetadata();
            if (!metadata.isConcrete() || !metadata.isIndependent()
                    || !component.match(reader, (MetadataReaderFactory) readers)) {
                continue;
            }
            names.add(metadata.getClassName());
            hasController |= controller.match(reader, (MetadataReaderFactory) readers);
        }
        if (!hasController) {
            return List.of();
        }
        List<Class<?>> result = new ArrayList<>();
        for (String name : names) {
            result.add(bundle.loadClass(name));
        }
        return result;
    }

    /**
     * bundle 内已注册的路由。
     *
     * @return 路由到方法的只读快照
     */
    public Map<RequestMappingInfo, HandlerMethod> handlers() {
        return Map.copyOf(this.mapping.getHandlerMethods());
    }

    /**
     * bundle 内 Controller Bean。
     *
     * @return Bean 名或类名到 Bean 实例的只读快照
     */
    public Map<String, Object> controllers() {
        Map<String, Object> result = new LinkedHashMap<>();
        this.mapping.getHandlerMethods().values().forEach(method -> {
            HandlerMethod resolved = method.createWithResolvedBean();
            Object bean = resolved.getBean();
            Object raw = method.getBean();
            String name = raw instanceof String text ? text : bean.getClass().getName();
            result.put(name, bean);
        });
        return Map.copyOf(result);
    }

    HandlerExecutionChain chain(HttpServletRequest request) throws Exception {
        try (OsgiClassLoaderScope ignored = new OsgiClassLoaderScope(this.classLoader)) {
            return this.mapping.getHandler(request);
        }
    }

    boolean acquire() {
        synchronized (this.lifecycle) {
            if (!this.accepting) {
                return false;
            }
            ++this.inFlight;
            return true;
        }
    }

    void retainTask() {
        synchronized (this.lifecycle) {
            if (this.closed || this.inFlight == 0) {
                throw new IllegalStateException("Bundle Web request has already completed");
            }
            ++this.inFlight;
        }
    }

    void release() {
        boolean destroy;
        synchronized (this.lifecycle) {
            if (this.inFlight <= 0) {
                throw new IllegalStateException("Unbalanced bundle request lease");
            }
            --this.inFlight;
            destroy = !this.accepting && this.inFlight == 0 && !this.closed;
            if (destroy) {
                this.closed = true;
            }
            this.lifecycle.notifyAll();
        }
        if (destroy) {
            this.destroy();
        }
    }

    void retire() {
        synchronized (this.lifecycle) {
            this.accepting = false;
        }
    }

    /**
     * 关闭子应用：停止接收新请求，最多等待指定毫秒让在途请求结束。
     *
     * @param timeoutMillis 等待上限
     */
    public void close(long timeoutMillis) {
        boolean destroy;
        this.retire();
        long deadline = System.nanoTime() + Math.max(0L, timeoutMillis) * 1_000_000L;
        synchronized (this.lifecycle) {
            while (this.inFlight > 0) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    log.warn("[OSGi-Web] bundle {} retained until {} requests finish", this.bundleId, this.inFlight);
                    return;
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(this.lifecycle, remaining);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            destroy = !this.closed;
            this.closed = true;
        }
        if (destroy) {
            this.destroy();
        }
    }

    private void destroy() {
        try (OsgiClassLoaderScope ignored = new OsgiClassLoaderScope(this.classLoader)) {
            try {
                this.servlet.destroy();
            } finally {
                this.context.close();
            }
        } catch (RuntimeException failure) {
            log.error("[OSGi-Web] bundle {} Web cleanup failed", this.bundleId, failure);
        }
    }

    void dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        try (OsgiClassLoaderScope ignored = new OsgiClassLoaderScope(this.classLoader)) {
            this.servlet.service(OsgiRequestLease.from(request).wrap(request), response);
        }
    }

    void setCorsConfigurationSource(CorsConfigurationSource source) {
        if (source != null) {
            this.mapping.setCorsConfigurationSource(source);
        }
    }

    public long bundleId() {
        return this.bundleId;
    }

    public String symbolicName() {
        return this.symbolicName;
    }

    public String version() {
        return this.version;
    }

    ClassLoader classLoader() {
        return this.classLoader;
    }

    public long startupMillis() {
        return this.startupMillis;
    }

    public int inFlight() {
        synchronized (this.lifecycle) {
            return this.inFlight;
        }
    }

    /**
     * bundle 内已注册的路由文本。
     *
     * @return 路由描述集合
     */
    public Set<String> routes() {
        Set<String> routes = new TreeSet<>();
        this.mapping.getHandlerMethods().keySet().forEach(info -> routes.add(info.toString()));
        return Set.copyOf(routes);
    }

    /**
     * 只在本 bundle 路由表中查找处理链的 DispatcherServlet。
     */
    private static final class PinnedDispatcherServlet extends DispatcherServlet {

        private PinnedDispatcherServlet(AnnotationConfigWebApplicationContext context) {
            super((WebApplicationContext) context);
        }

        @Override
        protected HandlerExecutionChain getHandler(HttpServletRequest request) throws Exception {
            HandlerExecutionChain original = OsgiRequestLease.from(request).chain();
            return new HandlerExecutionChain(original.getHandler(), original.getInterceptors());
        }
    }

    /**
     * bundle 子容器的 MVC 配置：只消费本 bundle 类加载器提供的 {@link WebMvcConfigurer}。
     */
    @Configuration(proxyBeanMethods = false)
    public static class BundleMvcConfiguration extends DelegatingWebMvcConfiguration {

        private final ApplicationContext local;

        /**
         * 构造 bundle MVC 配置。
         *
         * @param local 本 bundle 的子上下文
         */
        public BundleMvcConfiguration(ApplicationContext local) {
            this.local = local;
        }

        @Override
        @Autowired(required = false)
        public void setConfigurers(List<WebMvcConfigurer> configurers) {
            ClassLoader loader = this.local.getClassLoader();
            super.setConfigurers(configurers.stream()
                    .filter(configurer -> configurer.getClass().getClassLoader() == loader)
                    .toList());
        }

        @Override
        protected RequestMappingHandlerMapping createRequestMappingHandlerMapping() {
            return new RequestMappingHandlerMapping(this) {
                @Override
                protected void detectMappedInterceptors(List<HandlerInterceptor> out) {
                    out.addAll(obtainApplicationContext().getBeansOfType(MappedInterceptor.class).values());
                }
            };
        }
    }

    /**
     * 把 handler 交给子容器内按顺序排好的适配器。
     *
     * @param delegates 子容器中的适配器列表
     */
    private record LocalHandlerAdapter(List<HandlerAdapter> delegates) implements HandlerAdapter {

        @Override
        public boolean supports(Object handler) {
            return this.delegates.stream().anyMatch(adapter -> adapter.supports(handler));
        }

        @Override
        public ModelAndView handle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
            for (HandlerAdapter adapter : this.delegates) {
                if (!adapter.supports(handler)) {
                    continue;
                }
                return adapter.handle(request, response, handler);
            }
            throw new IllegalStateException("No bundle MVC adapter for " + handler.getClass().getName());
        }
    }

    /**
     * 子容器最小 ServletConfig：没有初始化参数。
     *
     * @param servletName    子容器 servlet 名
     * @param servletContext 宿主 Servlet 上下文
     */
    private record BundleServletConfig(String servletName, ServletContext servletContext) implements ServletConfig {

        @Override
        public String getServletName() {
            return this.servletName;
        }

        @Override
        public ServletContext getServletContext() {
            return this.servletContext;
        }

        @Override
        public String getInitParameter(String name) {
            return null;
        }

        @Override
        public Enumeration<String> getInitParameterNames() {
            return Collections.emptyEnumeration();
        }
    }
}
