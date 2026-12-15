package com.chua.starter.swagger.support.customize;

import io.swagger.v3.oas.models.Operation;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.web.method.HandlerMethod;

/**
 * SpringDoc Querydsl 兼容定制器。
 *
 * <p>SpringDoc 2.3.0 的 {@code QuerydslPredicateOperationCustomizer} 仍引用
 * Spring Data 4.1 已移除的 {@code org.springframework.data.util.TypeInformation}，
 * 在 AOT 阶段内省时会失败。本类只透传 {@code customize}，并在
 * {@code Knife4jConfiguration} 里以目标类名字符串注册 Bean 类型（不直接引用，
 * 避免编译期依赖本地仓缺失的 QueryDSL 制品），使
 * {@code SpringDocConfiguration$QuerydslProvider} 上的
 * {@code @ConditionalOnMissingBean} 退避；当前宿主并不依赖 QuerydslPredicate
 * 的文档展开，透传即可保证 Knife4j 文档入口与其余定制器正常工作。</p>
 */
public class QuerydslCompatibilityCustomizer implements GlobalOperationCustomizer {

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        return operation;
    }
}
