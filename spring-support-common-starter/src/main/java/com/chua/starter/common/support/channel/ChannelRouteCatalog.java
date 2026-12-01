package com.chua.starter.common.support.channel;

import com.chua.common.support.ai.chat.route.RouteTarget;

import java.util.Map;

/**
 * 渠道路由目录契约：账号模块把已启用渠道与模型的调用目标暴露给 AI，
 * AI 只依赖本接口，不感知渠道实体、渠道服务或渠道表。
 *
 * <p>实现由渠道归属方（account）提供为 Spring Bean；使用方按
 * {@code ObjectProvider<ChannelRouteCatalog>} 注入，缺失时按空目录降级，
 * 不得反向依赖实现模块。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface ChannelRouteCatalog {

    /**
     * 查询当前账号作用域可用的模型路由。
     *
     * @param scope 账号作用域（渠道归属方解释）
     * @return 模型或平台标识到调用目标的映射；无可用渠道时返回空映射
     */
    Map<String, RouteTarget> routes(String scope);
}
