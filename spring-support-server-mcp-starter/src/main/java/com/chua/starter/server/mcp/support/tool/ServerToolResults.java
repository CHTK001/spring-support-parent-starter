package com.chua.starter.server.mcp.support.tool;

import com.chua.common.support.lang.code.ReturnResult;

/**
 * 服务资产 MCP 工具的结果解包。
 *
 * <p>业务服务统一返回 {@link ReturnResult}：成功时把 {@code data} 直接交给
 * MCP 客户端，失败时抛出带业务码的异常，由 MCP 传输层转成
 * {@code isError=true} 的结果——不把空壳成功信封当作工具输出。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
final class ServerToolResults {

    /**
     * 工具类不允许实例化
     */
    private ServerToolResults() {
    }

    /**
     * 解包业务结果
     *
     * @param result 业务返回值
     * @param <T>    数据类型
     * @return 成功时的数据
     * @throws IllegalStateException 业务失败或未返回结果
     */
    static <T> T unwrap(ReturnResult<T> result) {
        if (result == null) {
            throw new IllegalStateException("业务服务未返回结果");
        }
        if (!result.isOk()) {
            throw new IllegalStateException("业务失败[" + result.getCode() + "]: " + result.getMsg());
        }
        return result.getData();
    }
}
