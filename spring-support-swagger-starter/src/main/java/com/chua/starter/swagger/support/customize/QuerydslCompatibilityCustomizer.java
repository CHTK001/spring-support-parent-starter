package com.chua.starter.swagger.support.customize;

import io.swagger.v3.oas.models.Operation;
import org.springdoc.core.customizers.QuerydslPredicateOperationCustomizer;
import org.springframework.web.method.HandlerMethod;

/**
 * SpringDoc Querydsl 兼容定制器。
 *
 * <p>SpringDoc 2.3.0 的 {@code QuerydslPredicateOperationCustomizer} 仍引用
 * Spring Data 4.1 已移除的 {@code org.springframework.data.util.TypeInformation}，
 * 在 AOT 阶段内省时会失败。本类继承同一目标类型并透传 {@code customize}，
 * 注册为目标类型 Bean 后可使 {@code SpringDocConfiguration$QuerydslProvider} 上的
 * {@code @ConditionalOnMissingBean} 直接退避；当前宿主并不依赖 QuerydslPredicate
 * 的文档展开，这里只做透传，保证 Knife4j 文档入口与其余定制器仍正常工作。</p>
 */
public class QuerydslCompatibilityCustomizer extends QuerydslPredicateOperationCustomizer {

    public QuerydslCompatibilityCustomizer() {
        super(null, null);
    }

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        return operation;
    }
}
