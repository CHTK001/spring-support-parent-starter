package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;

import java.io.IOException;
import java.nio.file.Path;

/** Business attachment of workspace-owned state to native Agent runtimes.
 * @author CH */
public final class AgentRuntimeStateConfigurer {

    /** Utility class. */
    private AgentRuntimeStateConfigurer() {
    }

    /**
     * Attaches business retention policy only to a runtime advertising native sessions.
     *
     * @param agent selected runtime
     * @param workspace authorized existing workspace
     */
    public static void configure(Agent agent, String workspace) {
        configure(agent, workspace, null);
    }

    /**
     * Attaches file retention and optional live native runtime ownership.
     *
     * @param agent selected runtime
     * @param workspace authorized existing workspace
     * @param resources application lifecycle registry; null uses invocation ownership
     */
    public static void configure(Agent agent, String workspace, AgentRuntimeResourceRegistry resources) {
        if (!agent.supportedFeatures().contains("native-session")
                && !agent.supportedFeatures().contains("runtime-state")) return;
        if (workspace == null || workspace.isBlank()) {
            throw new IllegalArgumentException("Native Agent persistence requires an authorized workspace");
        }
        try {
            agent.runtimeStateProvider(new WorkspaceAgentRuntimeStateProvider(Path.of(workspace), resources));
        } catch (IOException failure) {
            throw new IllegalStateException("Native Agent workspace state is unavailable");
        }
    }
}
