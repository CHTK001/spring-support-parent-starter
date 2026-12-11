package com.chua.starter.osgi.web;

import org.springframework.web.method.HandlerMethod;

/**
 * bundle 内部方法在宿主请求链上的标记类型。
 *
 * @author CH
 * @since 4.0.0.43
 */
final class OsgiHandlerMethod extends HandlerMethod {

    OsgiHandlerMethod(HandlerMethod method) {
        super(method);
    }
}
