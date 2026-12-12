package com.chua.starter.datalake.service;

import com.chua.datalake.support.spi.pipeline.PipelineEngine;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DlServiceRuntime} 门户测试。
 *
 * <p>只从启动/状态入口观测：未启动的服务状态必须带齐
 * {@code degraded/healthy} 与计数零值，不能让前端卡片把「未运行」误读成部分失败；
 * 已启动的单个 HTTP 采集器在运行时，同一组键必须是
 * {@code running=true / healthy=true / degraded=false}。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class DlServiceRuntimePortalTest {

    /**
     * 未启动服务：状态键齐全且为零值口径，healthy 必须为 false。
     */
    @Test
    void idleStatusCarriesDegradedAndHealthyKeys() {
        DlServiceRuntime runtime = new DlServiceRuntime(noopEngine());
        Map<String, Object> status = runtime.status("missing-service");
        assertFalse((Boolean) status.get("running"));
        assertFalse((Boolean) status.get("degraded"));
        assertFalse((Boolean) status.get("healthy"));
        assertEquals(0L, status.get("received"));
        assertEquals(0L, status.get("delivered"));
        assertEquals(0L, status.get("failed"));
        assertEquals(0L, status.get("dropped"));
        assertEquals(0L, status.get("queueDepth"));
        assertTrue(((java.util.List<?>) status.get("collectors")).isEmpty());
    }

    /**
     * 单个采集器运行时：degraded=false、healthy=true，且计数口径完整。
     */
    @Test
    void singleRunningCollectorIsHealthy() {
        DlServiceRuntime runtime = new DlServiceRuntime(noopEngine());
        DlServiceDefinition definition = new DlServiceDefinition(
                "portal-single",
                "门户单实例验收",
                "portal-pipeline",
                java.util.List.of(new DlServiceDefinition.CollectorSpec(
                        "passive", "HTTP", Map.of("capacity", 16), java.util.List.of("portal.src"))),
                true,
                0L,
                0L);
        runtime.start(definition);
        try {
            Map<String, Object> status = runtime.status("portal-single");
            assertTrue((Boolean) status.get("running"));
            assertFalse((Boolean) status.get("degraded"));
            assertTrue((Boolean) status.get("healthy"));
            assertEquals(1, runtime.statuses().size());
        } finally {
            runtime.stop("portal-single");
        }
        Map<String, Object> stopped = runtime.status("portal-single");
        assertFalse((Boolean) stopped.get("running"));
        assertFalse((Boolean) stopped.get("healthy"));
    }

    /**
     * 测试引擎：只满足接口，不执行管线副作用。
     */
    private PipelineEngine noopEngine() {
        return new PipelineEngine() {
            @Override
            public void execute(String pipelineId, com.chua.datalake.support.model.DataEnvelope envelope) {
            }
        };
    }
}
