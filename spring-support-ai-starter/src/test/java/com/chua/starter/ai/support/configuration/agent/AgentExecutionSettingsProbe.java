package com.chua.starter.ai.support.configuration.agent;

import com.chua.common.support.ai.agent.AgentMode;
import com.chua.starter.ai.support.manage.store.SysAiAgent;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 独立执行配置的边界与兼容性验证，不依赖数据库或远端模型。
 * @author CH
 */
class AgentExecutionSettingsProbe {

    @Test
    void historicalDefaultsDoNotEnableNewCapabilities() {
        var settings = AgentExecutionSettings.from(Map.of());
        assertNull(settings.runtimeProvider());
        assertNull(settings.mode());
        assertFalse(settings.decision().config().enabled());
        assertFalse(settings.decision().config().decisionTool());
        assertTrue(settings.shellTool());
        assertEquals(0, settings.retry().maxRetries());
        assertFalse(settings.compression().enabled());
    }

    @Test
    void runtimeModelAndDecisionAreIndependent() {
        SysAiAgent record = new SysAiAgent();
        record.setName("独立配置");
        record.setProviderId("deepseek-channel");
        record.setModel("deepseek-model");
        record.setStrategy(Map.of("runtime_provider", "codex-cli", "shell_tool", false,
                "mode", "SINGLE", "max_total_tokens", Long.toString(Long.MAX_VALUE),
                "decision", Map.of("enabled", true, "provider_id", "separate-decision-channel",
                        "model", "independent-decision-model", "minimum_confidence", 0.95d)));
        var profile = AgentRuntimeProfile.fromManaged(record);
        assertEquals("codex-cli", profile.execution().runtimeProvider());
        assertEquals(AgentMode.SINGLE, profile.execution().mode());
        assertEquals("separate-decision-channel", profile.execution().decision().providerId());
        assertEquals("independent-decision-model", profile.execution().decision().model());
        assertEquals(0.95d, profile.execution().decision().config().minimumConfidence());
        assertEquals(Long.MAX_VALUE, profile.maxTotalTokens());
        assertEquals("deepseek-model", record.getModel());
        assertFalse(profile.execution().shellTool());
    }

    @Test
    void decisionCannotBeEnabledWithoutAnActionAndChannel() {
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                Map.of("decision", Map.of("enabled", true))));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(Map.of("decision",
                Map.of("enabled", true, "provider_id", "d", "risk_assessment", false, "decision_tool", false))));
        for (double confidence : List.of(-0.1d, 1.01d, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                    Map.of("decision", Map.of("minimum_confidence", confidence))));
        }
        assertFalse(AgentExecutionSettings.from(Map.of("decision", Map.of("enabled", false)))
                .decision().config().enabled());
    }

    @Test
    void malformedTypesAndIntegerTruncationAreRejected() {
        for (Object value : List.of(-1, new BigDecimal("1.5"), "9223372036854775808", true)) {
            assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                    Map.of("plan_max_task", value)));
        }
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                Map.of("plan_max_task", "2147483648")));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(Map.of("shell_tool", "false")));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(Map.of("decision", List.of())));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(Map.of("mode", "UNKNOWN")));
    }

    @Test
    void retryAndCompressionBoundsKeepTheirMeaning() {
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                Map.of("retry", Map.of("base_delay_millis", 101, "max_delay_millis", 100))));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                Map.of("compression", Map.of("context_compression_threshold", 6, "retain_messages", 6))));
        assertThrows(IllegalArgumentException.class, () -> AgentExecutionSettings.from(
                Map.of("compression", Map.of("context_deviation_threshold", 0))));
        var settings = AgentExecutionSettings.from(Map.of("retry",
                Map.of("max_retries", 2, "base_delay_millis", 0, "max_delay_millis", 0, "backoff", "linear"),
                "compression", Map.of("enabled", true, "context_compression_threshold", 2,
                        "context_deviation_threshold", 1, "retain_messages", 0)));
        assertEquals(2, settings.retry().maxRetries());
        assertEquals("LINEAR", settings.retry().view().get("backoff"));
        assertEquals(0, settings.compression().retain());
    }

    @Test
    void profileCollectionsAndExecutionAreRetainedWhenRenamed() {
        var servers = new java.util.ArrayList<>(List.of("server-1"));
        var profile = new AgentRuntimeProfile("one", AgentRuntimeProfile.CapabilitySwitch.ON, servers,
                AgentRuntimeProfile.CapabilitySwitch.OFF, List.of(), false, false, 1, 100L,
                AgentExecutionSettings.from(Map.of("runtime_provider", "claude-code", "shell_tool", false)));
        servers.clear();
        assertEquals(List.of("server-1"), profile.mcpServers());
        assertThrows(UnsupportedOperationException.class, () -> profile.mcpServers().add("changed"));
        assertEquals(profile.execution(), profile.withAgentName("two").execution());
        assertTrue(profile.requiresAgent(false));
    }
}
