package com.chua.starter.mcp.support.tool;

/**
 * MCP 工具的副作用类型。
 *
 * <p>用于填充 MCP 的 {@code annotations} 提示字段：客户端可据此决定
 * 是否需要人工确认，服务端不做权限判定。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public enum McpToolKind {

    /**
     * 只读：查询列表、详情、运行状态
     */
    READ_ONLY(true, false),

    /**
     * 变更：启停节点、下推规则等可逆操作
     */
    MUTATING(false, false),

    /**
     * 破坏性：撤销规则等不可回滚操作
     */
    DESTRUCTIVE(false, true);

    /**
     * 是否只读
     */
    private final boolean readOnly;

    /**
     * 是否具有破坏性
     */
    private final boolean destructive;

    McpToolKind(boolean readOnly, boolean destructive) {
        this.readOnly = readOnly;
        this.destructive = destructive;
    }

    /**
     * 是否只读
     *
     * @return true 表示只读
     */
    public boolean isReadOnly() {
        return readOnly;
    }

    /**
     * 是否具有破坏性
     *
     * @return true 表示不可回滚
     */
    public boolean isDestructive() {
        return destructive;
    }
}
