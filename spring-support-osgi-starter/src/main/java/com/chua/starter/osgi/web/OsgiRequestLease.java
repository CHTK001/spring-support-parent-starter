package com.chua.starter.osgi.web;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.async.CallableProcessingInterceptor;
import org.springframework.web.context.request.async.WebAsyncUtils;
import org.springframework.web.servlet.HandlerExecutionChain;

import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 一次 bundle 请求的租约：请求分发期间持有 bundle 子容器，异步完成后再释放。
 *
 * <p>同步请求在 {@link #afterDispatch(HttpServletRequest)} 结束时释放；异步请求改由
 * {@link AsyncListener} 的完成回调释放，避免 bundle 卸载时子容器被提前销毁。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
final class OsgiRequestLease implements AsyncListener {

    static final String ATTRIBUTE = OsgiRequestLease.class.getName();

    private final OsgiBundleWebApplication application;
    private final HandlerExecutionChain chain;
    private final OsgiHandlerMethod handler;
    private final AtomicBoolean released = new AtomicBoolean();
    private volatile boolean asynchronous;

    OsgiRequestLease(OsgiBundleWebApplication application, HandlerExecutionChain chain, OsgiHandlerMethod handler) {
        this.application = application;
        this.chain = chain;
        this.handler = handler;
    }

    static OsgiRequestLease find(HttpServletRequest request) {
        Object value = request.getAttribute(ATTRIBUTE);
        return value instanceof OsgiRequestLease lease ? lease : null;
    }

    static OsgiRequestLease from(HttpServletRequest request) {
        OsgiRequestLease lease = find(request);
        if (lease == null || lease.released.get()) {
            throw new IllegalStateException("Missing or completed OSGi request lease");
        }
        return lease;
    }

    HandlerExecutionChain chain() {
        return this.chain;
    }

    OsgiHandlerMethod handler() {
        if (this.released.get()) {
            throw new IllegalStateException("OSGi request has already completed");
        }
        return this.handler;
    }

    void bind(HttpServletRequest request) {
        request.setAttribute(ATTRIBUTE, this);
    }

    HttpServletRequest wrap(HttpServletRequest request) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public AsyncContext startAsync() {
                return OsgiRequestLease.this.listen(super.startAsync());
            }

            @Override
            public AsyncContext startAsync(ServletRequest req, ServletResponse res) {
                return OsgiRequestLease.this.listen(super.startAsync(req, res));
            }
        };
    }

    private synchronized AsyncContext listen(AsyncContext context) {
        if (!this.asynchronous) {
            this.asynchronous = true;
            try {
                context.addListener(this);
            } catch (IllegalStateException completed) {
                this.release();
            }
        }
        return context;
    }

    synchronized void afterDispatch(HttpServletRequest request) {
        if (!this.asynchronous && request.isAsyncStarted()) {
            this.listen(request.getAsyncContext());
        }
        if (!this.asynchronous) {
            this.release();
        }
    }

    synchronized void release() {
        if (this.released.compareAndSet(false, true)) {
            this.application.release();
        }
    }

    void dispatch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        WebAsyncUtils.getAsyncManager(request).registerCallableInterceptor(ATTRIBUTE, new CallableScope());
        this.application.dispatch(request, response);
    }

    @Override
    public void onComplete(AsyncEvent event) {
        this.release();
    }

    @Override
    public void onTimeout(AsyncEvent event) {
    }

    @Override
    public void onError(AsyncEvent event) {
    }

    @Override
    public void onStartAsync(AsyncEvent event) {
        event.getAsyncContext().addListener(this);
    }

    /**
     * 异步任务执行期间保持 bundle 类加载器与租约，任务结束即还原。
     */
    private final class CallableScope implements CallableProcessingInterceptor {

        private final ThreadLocal<OsgiClassLoaderScope> scope = new ThreadLocal<>();

        private CallableScope() {
        }

        @Override
        public <T> void preProcess(NativeWebRequest request, Callable<T> task) {
            OsgiRequestLease lease = OsgiRequestLease.this;
            synchronized (lease) {
                if (lease.released.get()) {
                    throw new IllegalStateException("OSGi Callable completed before execution");
                }
                lease.application.retainTask();
            }
            try {
                this.scope.set(new OsgiClassLoaderScope(lease.application.classLoader()));
            } catch (Error | RuntimeException failure) {
                lease.application.release();
                throw failure;
            }
        }

        @Override
        public <T> void postProcess(NativeWebRequest request, Callable<T> task, Object result) {
            OsgiClassLoaderScope current = this.scope.get();
            if (current != null) {
                try {
                    current.close();
                } finally {
                    this.scope.remove();
                    OsgiRequestLease.this.application.release();
                }
            }
        }
    }
}
