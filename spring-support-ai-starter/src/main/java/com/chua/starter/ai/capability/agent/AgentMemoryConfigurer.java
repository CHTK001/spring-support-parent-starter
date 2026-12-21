package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.memory.FileMemoryStore;
import com.chua.common.support.ai.memory.MemoryConfig;
import com.chua.common.support.utils.DigestUtils;
import com.chua.common.support.utils.PathContainment;

import java.nio.file.Path;

/**
 * 业务后端决定 Agent 记忆和压缩基线的持久策略；底层仅消费注入的存储契约。
 * @author CH
 */
public final class AgentMemoryConfigurer {
    private AgentMemoryConfigurer() { }

    /**
     * 按已授权工作目录显式装配文件记忆，不改变长期记忆开关。
     *
     * @param agent 已创建运行时
     * @param profile 已解析的业务配置
     * @param workspace 已通过业务归属校验的目录
     */
    public static void configure(Agent agent, AgentRuntimeProfile profile, String workspace) {
        configure(agent, profile, workspace, null);
    }

    /**
     * 将可共享的长期记忆与会话独立的压缩基线分别交给运行时。
     * @param agent 已创建运行时
     * @param profile 业务配置
     * @param workspace 已授权目录
     * @param sessionScope 业务会话身份，启用压缩时必填
     */
    public static void configure(Agent agent, AgentRuntimeProfile profile, String workspace, String sessionScope) {
        boolean memory = profile.memory() && agent.supportedFeatures().contains("memory");
        boolean compression = profile.execution().compression().enabled()
                && agent.supportedFeatures().contains("compression");
        if (!memory && !compression) {
            return;
        }
        if (workspace == null || workspace.isBlank()) {
            throw new IllegalArgumentException("持久记忆必须有已授权的工作目录");
        }
        if (compression && (sessionScope == null || sessionScope.isBlank())) {
            throw new IllegalArgumentException("压缩基线必须有独立会话身份");
        }
        Path root = Path.of(workspace).toAbsolutePath().normalize();
        FileMemoryStore store = memory ? fileStore(root, root.resolve(".agent/memory"), 2000) : null;
        FileMemoryStore compressionStore = compression ? fileStore(root,
                root.resolve(".agent/compression").resolve(DigestUtils.sha256(sessionScope)), Integer.MAX_VALUE) : null;
        agent.memoryConfig(MemoryConfig.builder().enabled(memory).store(store)
                .compressionStore(compressionStore).build());
    }

    /** @param root 授权根 @param directory 显式存储目录 @param maxLength 文本上限 @return 文件适配器 */
    private static FileMemoryStore fileStore(Path root, Path directory, int maxLength) {
        Path storage = PathContainment.requireUnaliased(root, directory);
        PathContainment.requireUnaliased(root, storage.resolve("memory"));
        FileMemoryStore store = new FileMemoryStore(MemoryConfig.builder().workspace(storage.toString())
                .maxContentLength(maxLength).build());
        PathContainment.requireUnaliased(root, storage.resolve("memory"));
        return store;
    }

}
