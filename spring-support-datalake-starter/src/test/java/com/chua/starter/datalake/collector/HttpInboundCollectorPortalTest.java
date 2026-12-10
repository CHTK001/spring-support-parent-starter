package com.chua.starter.datalake.collector;

import com.chua.datalake.support.model.DataEnvelope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link HttpInboundCollector} 门户测试。
 *
 * <p>只从对外入口观测行为：{@code offer(source, payload)} 入队后是否按
 * 「源 → 管线」映射投递给 {@code DataHandler}、未绑定源是否拒绝、
 * 停止后是否不再接收。队列与线程属实现细节，断言一律以「处理器收到了什么」为准。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class HttpInboundCollectorPortalTest {

    /**
     * 已绑定源的数据必须原样投递到对应管线。
     */
    @Test
    void boundSourceIsDeliveredToBoundPipeline() throws Exception {
        HttpInboundCollector collector = new HttpInboundCollector(16);
        List<DataEnvelope> received = new CopyOnWriteArrayList<>();
        collector.setHandler((pipelineId, envelope) -> received.add(envelope));
        collector.registerMapping("device.events", "pipeline-1");
        collector.start();
        try {
            assertTrue(collector.offer("device.events", Map.of("temperature", 21)));
            await(() -> received.size() == 1, 2000);
            DataEnvelope envelope = received.get(0);
            assertEquals("pipeline-1", envelope.getPipelineId());
            assertEquals(21, envelope.getParsed().get("temperature"));
            Map<String, Object> status = collector.getStatus();
            assertEquals(1L, status.get("received"));
            assertEquals(1L, status.get("delivered"));
        } finally {
            collector.stop();
        }
    }

    /**
     * 未绑定管线的源必须拒绝入队并计数，不能投给任意管线。
     */
    @Test
    void unboundSourceIsRejected() {
        HttpInboundCollector collector = new HttpInboundCollector(16);
        List<DataEnvelope> received = new ArrayList<>();
        collector.setHandler((pipelineId, envelope) -> received.add(envelope));
        collector.start();
        try {
            assertFalse(collector.offer("unknown.source", Map.of("x", 1)));
            assertEquals(0, received.size());
            assertEquals(1L, collector.getStatus().get("dropped"));
        } finally {
            collector.stop();
        }
    }

    /**
     * 停止后不得再接收数据（对应控制台的「停用采集器」）。
     */
    @Test
    void stoppedCollectorRejectsData() {
        HttpInboundCollector collector = new HttpInboundCollector(16);
        collector.setHandler((pipelineId, envelope) -> {
        });
        collector.registerMapping("s", "p");
        collector.start();
        collector.stop();

        assertFalse(collector.isRunning());
        assertFalse(collector.offer("s", Map.of("x", 1)));
    }

    /**
     * 轮询等待条件成立，超时即失败。
     *
     * @param condition 条件
     * @param timeoutMs 上限
     */
    private void await(java.util.function.BooleanSupplier condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
        throw new AssertionError("等待条件超时: " + timeoutMs + "ms");
    }
}
