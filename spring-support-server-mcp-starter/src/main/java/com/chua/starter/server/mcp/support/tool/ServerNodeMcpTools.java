package com.chua.starter.server.mcp.support.tool;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chua.starter.mcp.support.tool.McpSchemas;
import com.chua.starter.mcp.support.tool.McpToolArguments;
import com.chua.starter.mcp.support.tool.McpToolContributor;
import com.chua.starter.mcp.support.tool.McpToolDefinition;
import com.chua.starter.server.support.server.model.FrpRuleManageVO;
import com.chua.starter.server.support.server.model.ServerNodeView;
import com.chua.starter.server.support.service.ServerManageService;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 服务器节点与 FRP 规则的 MCP 工具。
 *
 * <p>数据与命令全部经 {@link ServerManageService}，不触达节点注册表、Mapper
 * 或数据库；节点启停、规则下推与撤销的实际语义仍由服务管理模块定义。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ServerNodeMcpTools implements McpToolContributor {

    /**
     * 新建节点支持的监听引擎数量上限不在这里约束，本类只关心 FRP 规则类型
     */
    private static final Set<String> RULE_TYPES = Set.of("expose", "map");

    /**
     * 端口取值范围下限
     */
    private static final int MIN_PORT = 1;

    /**
     * 端口取值范围上限
     */
    private static final int MAX_PORT = 65535;

    /**
     * 服务管理服务
     */
    private final ServerManageService serverManageService;

    /**
     * 构造服务器节点工具集
     *
     * @param serverManageService 服务管理服务
     */
    public ServerNodeMcpTools(ServerManageService serverManageService) {
        this.serverManageService = serverManageService;
    }

    /**
     * 声明服务节点与 FRP 规则工具
     *
     * @return 工具定义列表
     */
    @Override
    public List<McpToolDefinition> contribute() {
        return List.of(nodeList(), nodeDetail(), nodeStart(), nodeStop(),
                frpRuleList(), frpRulePush(), frpRuleRevoke());
    }

    /**
     * 服务节点分页查询
     *
     * @return 工具定义
     */
    private McpToolDefinition nodeList() {
        return McpToolDefinition.readOnly("server_node_list", "服务节点列表",
                "分页查询服务管理中的协议服务器节点（HTTP / HTTP_PROXY / TCP_PROXY / SIP / FRP / ROOM），"
                        + "返回运行状态、监听地址、访问地址与最近错误。",
                McpSchemas.object(Map.of(
                        "keyword", McpSchemas.string("关键字，命中名称 / 协议 / 监听 / 后端 / 报错"),
                        "protocol", McpSchemas.string("协议编码精确匹配，例如 FRP、SIP"),
                        "status", McpSchemas.string("运行状态精确匹配：RUNNING / STOPPED / ERROR"),
                        "sort", McpSchemas.string("排序口径：name / port / status"),
                        "page", McpSchemas.integer("页码，从 1 开始，默认 1"),
                        "size", McpSchemas.integer("每页条数，默认 20，服务端封顶 500")
                )),
                arguments -> {
                    int pageNo = (int) arguments.longValue("page", 1L);
                    int pageSize = (int) arguments.longValue("size", 20L);
                    Page<ServerNodeView> page = ServerToolResults.unwrap(serverManageService.page(
                            arguments.string("keyword"), arguments.string("protocol"),
                            arguments.string("status"), arguments.string("sort"), pageNo, pageSize));
                    return new NodePage(page.getTotal(), page.getCurrent(), page.getSize(), page.getRecords());
                });
    }

    /**
     * 服务节点详情
     *
     * @return 工具定义
     */
    private McpToolDefinition nodeDetail() {
        return McpToolDefinition.readOnly("server_node_detail", "服务节点详情",
                "查询单个服务节点的完整视图，包含协议、引擎、监听地址、协议专属配置、过滤器链与运行状态。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("节点标识")
                ), "id"),
                arguments -> ServerToolResults.unwrap(
                        serverManageService.detail(arguments.requireLong("id"))));
    }

    /**
     * 启动服务节点
     *
     * @return 工具定义
     */
    private McpToolDefinition nodeStart() {
        return McpToolDefinition.mutating("server_node_start", "启动服务节点",
                "启动指定的服务节点并返回启动后的节点视图；定义保留，可再次停止。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("节点标识")
                ), "id"),
                arguments -> ServerToolResults.unwrap(
                        serverManageService.start(arguments.requireLong("id"))));
    }

    /**
     * 停止服务节点
     *
     * @return 工具定义
     */
    private McpToolDefinition nodeStop() {
        return McpToolDefinition.mutating("server_node_stop", "停止服务节点",
                "停止指定的服务节点并释放监听端口，节点定义保留；返回停止后的节点视图。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("节点标识")
                ), "id"),
                arguments -> ServerToolResults.unwrap(
                        serverManageService.stop(arguments.requireLong("id"))));
    }

    /**
     * FRP 规则查询
     *
     * @return 工具定义
     */
    private McpToolDefinition frpRuleList() {
        return McpToolDefinition.readOnly("frp_rule_list", "FRP 规则查询",
                "查询 FRP 节点当前登记的在线客户端、暴露规则（提供方）与映射规则（访问方）。仅运行中的 FRP 节点可查。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("FRP 节点标识")
                ), "id"),
                arguments -> ServerToolResults.unwrap(
                        serverManageService.frpRules(arguments.requireLong("id"))));
    }

    /**
     * FRP 规则下推
     *
     * @return 工具定义
     */
    private McpToolDefinition frpRulePush() {
        return McpToolDefinition.mutating("frp_rule_push", "下推 FRP 规则",
                "向指定 FRP 客户端下推一条新规则：expose=把本机 localPort 服务以 targetHost:targetPort 对外提供，"
                        + "map=在本机监听 localPort 并转发到 targetHost:targetPort。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("FRP 节点标识"),
                        "clientId", McpSchemas.string("接收规则的客户端标识"),
                        "type", McpSchemas.string("规则类型：expose（暴露）或 map（映射）"),
                        "targetHost", McpSchemas.string("目标地址"),
                        "targetPort", McpSchemas.integer("目标端口"),
                        "localPort", McpSchemas.integer("本地端口")
                ), "id", "clientId", "type", "targetHost", "targetPort", "localPort"),
                arguments -> {
                    long nodeId = arguments.requireLong("id");
                    String type = requireRuleType(arguments.requireString("type"));
                    FrpRuleManageVO.FrpRuleRequest request = new FrpRuleManageVO.FrpRuleRequest();
                    request.setClientId(arguments.requireString("clientId"));
                    request.setType(type);
                    request.setTargetHost(arguments.requireString("targetHost"));
                    request.setTargetPort(requirePort(arguments, "targetPort"));
                    request.setLocalPort(requirePort(arguments, "localPort"));
                    ServerToolResults.unwrap(serverManageService.frpPushRule(nodeId, request));
                    return Map.of("nodeId", nodeId, "clientId", request.getClientId(),
                            "type", type, "pushed", true);
                });
    }

    /**
     * FRP 规则撤销
     *
     * @return 工具定义
     */
    private McpToolDefinition frpRuleRevoke() {
        return McpToolDefinition.destructive("frp_rule_revoke", "撤销 FRP 规则",
                "撤销 FRP 节点上的一条规则：服务端移除登记并下推删除指令，客户端停止本地监听。",
                McpSchemas.object(Map.of(
                        "id", McpSchemas.integer("FRP 节点标识"),
                        "type", McpSchemas.string("规则类型：expose 或 map"),
                        "ruleId", McpSchemas.string("规则标识")
                ), "id", "type", "ruleId"),
                arguments -> {
                    long nodeId = arguments.requireLong("id");
                    String type = requireRuleType(arguments.requireString("type"));
                    String ruleId = arguments.requireString("ruleId");
                    ServerToolResults.unwrap(serverManageService.frpRevokeRule(nodeId, type, ruleId));
                    return Map.of("nodeId", nodeId, "type", type, "ruleId", ruleId, "revoked", true);
                });
    }

    /**
     * 校验并归一 FRP 规则类型
     *
     * @param type 原始类型
     * @return 小写类型
     */
    private static String requireRuleType(String type) {
        String normalized = type.toLowerCase(Locale.ROOT);
        if (!RULE_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("参数 type 只支持 expose 或 map: " + type);
        }
        return normalized;
    }

    /**
     * 读取并校验端口
     *
     * @param arguments 调用参数
     * @param name      参数名
     * @return 端口
     */
    private static int requirePort(McpToolArguments arguments, String name) {
        long port = arguments.requireLong(name);
        if (port < MIN_PORT || port > MAX_PORT) {
            throw new IllegalArgumentException("参数 " + name + " 必须是 1~65535 的端口: " + port);
        }
        return (int) port;
    }

    /**
     * 服务节点分页结果
     *
     * @param total   总条数
     * @param current 当前页码
     * @param size    每页条数
     * @param records 当前页节点
     */
    public record NodePage(long total, long current, long size, List<ServerNodeView> records) {
    }
}
