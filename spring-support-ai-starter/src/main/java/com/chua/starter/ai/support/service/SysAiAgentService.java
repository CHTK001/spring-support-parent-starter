package com.chua.starter.ai.support.service;

import com.chua.starter.ai.support.manage.store.SysAiAgent;
import com.chua.common.support.ai.agent.Agent;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI Agent 管理服务。
 *
 * <p>提供主 Agent / 子 Agent 的 CRUD、编排图保存加载、以及将 DB 配置的
 * Agent 动态构建为底层 {@code Agent} 并注册到 {@code AgentRegistry} 的能力。
 * 每个 Agent 可独立配置模型（提供者 + 模型）、MCP、Skill、系统提示符 与策略。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
public interface SysAiAgentService {

    /**
     * 按唯一名称读取主 Agent 配置。
     * @param name 名称
     * @return 当前记录，不存在时返回 null
     */
    SysAiAgent findAgentByName(String name);

    /**
     * 为当前会话装配托管 Agent 的独立子实例；资源由返回的关闭动作释放。
     * @param name 已配置主 Agent 名称
     * @param runtime 本轮独立主实例
     * @param workspace 当前账号会话工作目录
     * @return 子实例关闭动作
     */
    AutoCloseable configureSessionSubAgents(String name, Agent runtime, String workspace);

    /**
     * 查询全部主 Agent（含子 Agent）。
     *
     * @return 主 Agent 列表
     */
    List<Map<String, Object>> listAgents();

    /**
     * 查询单个 Agent（含子 Agent）。
     *
     * @param agentId Agent 标识
     * @return Agent 详情（含子 Agent 列表）
     */
    Map<String, Object> getAgent(String agentId);

    /**
     * 创建主 Agent。
     *
     * @param body 创建请求
     * @return 创建后的 Agent
     */
    Map<String, Object> createAgent(Map<String, Object> body);

    /**
     * 更新主 Agent。
     *
     * @param agentId Agent 标识
     * @param body    更新请求
     * @return 更新后的 Agent
     */
    Map<String, Object> updateAgent(String agentId, Map<String, Object> body);

    /**
     * 删除主 Agent（级联删除子 Agent）。
     *
     * @param agentId Agent 标识
     */
    void deleteAgent(String agentId);

    /**
     * 创建子 Agent。
     *
     * @param agentId 主 Agent 标识
     * @param body    子 Agent 请求
     * @return 创建后的子 Agent
     */
    Map<String, Object> createSubAgent(String agentId, Map<String, Object> body);

    /**
     * 更新子 Agent。
     *
     * @param agentId 主 Agent 标识
     * @param subId   子 Agent 标识
     * @param body    更新请求
     * @return 更新后的子 Agent
     */
    Map<String, Object> updateSubAgent(String agentId, String subId, Map<String, Object> body);

    /**
     * 删除子 Agent。
     *
     * @param agentId 主 Agent 标识
     * @param subId   子 Agent 标识
     */
    void deleteSubAgent(String agentId, String subId);

    /**
     * 保存编排图（节点 + 连线），持久化到编排配置。
     *
     * @param agentId Agent 标识
     * @param body    { 节点, edges }
     * @return 保存结果
     */
    Map<String, Object> saveOrchestration(String agentId, Map<String, Object> body);

    /**
     * 加载编排图。
     *
     * @param agentId Agent 标识
     * @return { 节点, edges, mode }
     */
    Map<String, Object> getOrchestration(String agentId);

    /**
     * 按所选模式执行：流水线依图排序、扇出并行、其它模式交给真实 Agent 运行时。
     *
     * @param agentId 主 Agent 标识
     * @param input   初始输入
     * @return 各子 Agent 输出与最终汇总输出
     */
    Map<String, Object> runOrchestration(String agentId, String input);

    /**
     * 直接调用单个子 Agent（角色子代理手动调用路径）。
     *
     * <p>与 {@link #runOrchestration} 的区别：不做拓扑编排，只执行指定的
     * 子 Agent 一次（使用其独立引擎、模型、提示词和执行配置），返回其输出。供会话侧
     * {@code POST /v2/sessions/{id}/sub-agents/invoke} 使用。</p>
     *
     * @param subAgentId 子 Agent 标识（必须是有主 Agent 的子 Agent 且已启用）
     * @param input      用户输入
     * @return {agentId, name, masterId, input, output}
     */
    Map<String, Object> invokeSubAgent(String subAgentId, String input);

    /**
     * 将 Agent 注册为模型（Agent-as-模型），使其可被对话链路选择。
     *
     * @param agentId   Agent 标识
     * @param modelName 模型名（可选，缺省 {@code agent-<name>}）
     * @return 注册结果
     */
    Map<String, Object> registerAsModel(String agentId, String modelName);

    /**
     * 取消注册 Agent 模型，从对话注册中心移除。
     *
     * @param agentId Agent 标识
     */
    void unregisterModel(String agentId);

    /**
     * 查询 Agent 是否已注册为模型。
     *
     * @param agentId Agent 标识
     * @return 注册状态（含 模型名称，未注册时 模型_名称 为 空）
     */
    Map<String, Object> getRegisteredModelInfo(String agentId);

    /**
     * 获取所有已注册的 Agent 模型名称。
     *
     * @return 模型名称集合
     */
    Set<String> getRegisteredAgentModelNames();

    /**
     * 构建并注册 Agent 到 Agentregistry（重建运行时）。
     *
     * @param agent DB Agent 配置
     */
    void rebuildAgent(SysAiAgent agent);

    /**
     * 按主 Agent 名从运行时重建（供编排保存后热更新）。
     *
     * @param agentId Agent 标识
     */
    void rebuildAgentById(String agentId);
}
