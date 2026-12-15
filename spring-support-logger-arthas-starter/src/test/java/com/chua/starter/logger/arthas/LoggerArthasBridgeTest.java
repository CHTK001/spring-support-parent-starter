package com.chua.starter.logger.arthas;

import com.chua.common.support.apm.OtnlQuery;
import com.chua.common.support.apm.model.OtnlTrace;
import com.chua.starter.logger.event.LoggerEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Logger Arthas 桥门户测试。
 * <p>
 * 挂在桥门户 {@link LoggerArthasClient} 上：用本地 telnet 桩（真实 socket，只替换 Arthas 服务端）
 * 断言受限诊断 → 结构化解析 → 链路读侧（{@link ArthasOtnlEngine}）→ 集成日志三条路的业务结论：
 * 采样行解析出根+嵌套节点、诊断链路挂父链路、集成事件带 traceId/parentTraceId 落总线、
 * 校验拒绝通配符与越界参数、未登记持有者时引擎报不可用。
 * 不打外网、不 mock 桥接逻辑。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class LoggerArthasBridgeTest {

    private ArthasStub stub;
    private LoggerArthasClient client;
    private final List<LoggerEvent> published = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stub = new ArthasStub();
        LoggerArthasProperties properties = new LoggerArthasProperties();
        properties.setHost("127.0.0.1");
        properties.setTelnetPort(stub.port());
        properties.setServiceName("arthas-bridge-test");
        properties.setTimeoutMs(10_000L);
        properties.setTimeoutSeconds(5);
        properties.setMaxSamples(2);
        client = new LoggerArthasClient(properties);
        client.setEventPublisher(events -> published.addAll(events));
        LoggerArthasHolder.register(client);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        LoggerArthasHolder.unregister(client);
        stub.close();
    }

    @Test
    void diagnoseParsesNestedTraceAndPublishesIntegrationLogs() {
        MDC.put("traceId", "parenttrace0001");
        LoggerArthasDiagnostic diagnostic = client.diagnose(
                "com.example.OrderService", "submit", 2, 5, stub.port());

        assertTrue(diagnostic.success(), diagnostic.message());
        assertEquals("parenttrace0001", diagnostic.parentTraceId());
        assertEquals(32, diagnostic.traceId().length());
        assertEquals(2, diagnostic.spans().size());
        // 根节点为目标方法，嵌套节点深度 1 且耗时来自 cost
        assertEquals("submit", diagnostic.spans().get(0).methodName());
        assertEquals(0, diagnostic.spans().get(0).depth());
        assertEquals("checkStock", diagnostic.spans().get(1).methodName());
        assertEquals(1, diagnostic.spans().get(1).depth());
        assertTrue(diagnostic.spans().get(0).durationMs() >= 100);
        // 集成日志：1 行结论 + 2 行采样节点，父子链路可回读
        assertEquals(3, published.size());
        assertEquals("arthas.diagnostic", published.get(0).getLogger());
        assertEquals(diagnostic.traceId(), published.get(0).getTraceId());
        assertEquals("parenttrace0001", published.get(0).getMdc().get("arthas.parentTraceId"));
        assertEquals("arthas.trace", published.get(1).getLogger());
        assertEquals("INFO", published.get(1).getLevel());
        assertTrue(published.get(1).getMessage().contains("submit"));
    }

    @Test
    void engineReadsDiagnosticChainViaSpiHolder() {
        LoggerArthasDiagnostic diagnostic = client.diagnose(
                "com.example.OrderService", "submit", 2, 5, stub.port());
        ArthasOtnlEngine engine = new ArthasOtnlEngine();

        assertEquals("arthas", engine.name());
        // telnet 已通（有诊断样本）即算可用：attach 失败时也不掩盖已采集链路
        assertTrue(engine.status().available(), engine.status().message());
        OtnlTrace trace = engine.trace(diagnostic.traceId());
        assertNotNull(trace);
        assertEquals(2, trace.spanCount());
        assertEquals("com.example.OrderService#submit", trace.endpointName());
        // 父子关系：子节点 parentSpanId 指向根
        assertNull(trace.spans().get(0).parentSpanId());
        assertEquals("0", trace.spans().get(1).parentSpanId());
        // traces 列表能查到本次链路；不存在的 traceId 返回 null 不伪造
        assertFalse(engine.traces(OtnlQuery.empty()).isEmpty());
        assertNull(engine.trace("deadbeefdeadbeefdeadbeefdeadbeef"));
    }

    @Test
    void parentTraceWinsOverCurrentTraceInMdc() {
        MDC.put("traceId", "current0001");
        MDC.put("parentTraceId", "parent0001");
        LoggerArthasDiagnostic diagnostic = client.diagnose(
                "com.example.OrderService", "submit", 1, 5, stub.port());
        assertEquals("parent0001", diagnostic.parentTraceId());
    }

    @Test
    void rejectsWildcardAndOutOfRangeArguments() {
        assertThrows(IllegalArgumentException.class, () ->
                client.diagnose("com.example.*", "submit", 1, 5, stub.port()));
        assertThrows(IllegalArgumentException.class, () ->
                client.diagnose("com.example.OrderService", "submit#{target}", 1, 5, stub.port()));
        assertThrows(IllegalArgumentException.class, () ->
                client.diagnose("com.example.OrderService", "submit", 9, 5, stub.port()));
        assertThrows(IllegalArgumentException.class, () ->
                client.diagnose("com.example.OrderService", "submit", 1, 99, stub.port()));
        assertThrows(IllegalArgumentException.class, () ->
                client.diagnose("java.util.ArrayList", "size", 1, 5, stub.port()));
        // 拒绝后不落诊断、不发集成日志
        assertTrue(client.diagnostics().isEmpty());
        assertTrue(published.isEmpty());
    }

    @Test
    void unavailableWhenHolderEmpty() {
        LoggerArthasHolder.unregister(client);
        ArthasOtnlEngine engine = new ArthasOtnlEngine();
        assertFalse(engine.status().available());
        assertTrue(engine.status().message().contains("未装配"));
        assertTrue(engine.traces(OtnlQuery.empty()).isEmpty());
    }

    /**
     * 本地 telnet 桩：真实 socket 服务，只模拟 Arthas telnet 提示符与 trace 输出。
     * 收到 trace 命令后吐两行采样（根 + 嵌套），再发提示符。
     */
    private static final class ArthasStub implements AutoCloseable {
        private final ServerSocket server;
        private final Thread thread;
        private final AtomicReference<String> lastCommand = new AtomicReference<>("");

        ArthasStub() throws Exception {
            server = new ServerSocket();
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            thread = new Thread(this::serve, "arthas-stub");
            thread.setDaemon(true);
            thread.start();
        }

        int port() {
            return server.getLocalPort();
        }

        String lastCommand() {
            return lastCommand.get();
        }

        private void serve() {
            try (Socket socket = server.accept()) {
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                OutputStream out = socket.getOutputStream();
                out.write("[arthas@stub]$ ".getBytes(StandardCharsets.UTF_8));
                out.flush();
                String command = reader.readLine();
                lastCommand.set(command == null ? "" : command);
                // 真实 TraceView 格式：树头一行 + 树节点行（根 `---[耗时]、子 +---[耗时]）
                out.write(("ts=2026-12-15 10:00:00;thread_name=main;id=1;is_daemon=false;priority=5;TCCL=x\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(("`---[120.5ms] com.example.OrderService:submit() #12\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write(("+---[80.0ms] com.example.OrderService:checkStock() #20\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.write("[arthas@stub]$ ".getBytes(StandardCharsets.UTF_8));
                out.flush();
                // 等客户端 Ctrl-C 或关闭
                reader.readLine();
            } catch (Exception ignored) {
                // 桩线程随用例结束被关闭
            }
        }

        @Override
        public void close() {
            try {
                server.close();
            } catch (Exception ignored) {
                // 重复关闭无害
            }
        }
    }
}
