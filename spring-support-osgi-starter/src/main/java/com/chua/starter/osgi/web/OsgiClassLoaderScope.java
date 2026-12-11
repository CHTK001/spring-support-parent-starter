package com.chua.starter.osgi.web;

/**
 * 临时切换线程上下文类加载器的作用域。
 *
 * <p>进入 bundle 的 MVC 子容器执行前后切换 TCCL，确保框架按 bundle 的类加载器解析类型。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
final class OsgiClassLoaderScope implements AutoCloseable {

    private final Thread thread = Thread.currentThread();
    private final ClassLoader previous = this.thread.getContextClassLoader();

    OsgiClassLoaderScope(ClassLoader loader) {
        this.thread.setContextClassLoader(loader);
    }

    @Override
    public void close() {
        this.thread.setContextClassLoader(this.previous);
    }
}
