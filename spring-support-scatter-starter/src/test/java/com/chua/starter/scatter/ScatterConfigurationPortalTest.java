package com.chua.starter.scatter;

import com.chua.common.support.scatter.Scatter;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration;
import com.chua.starter.scatter.support.configuration.ScatterManagementConfiguration;
import com.chua.starter.scatter.support.event.ScatterMemberEvent;
import com.chua.starter.scatter.support.event.ScatterMemberEventHistory;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterSyncState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindResult;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * scatter starter 门户测试：只断言调用方能观察到的契约结论
 * （默认开启、显式关闭、端口推导），不测内部实现细节。
 */
class ScatterConfigurationPortalTest {

    private AnnotationConfigApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
            context = null;
        }
    }

    private AnnotationConfigApplicationContext newContext(Map<String, Object> props) {
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", props));
        context.register(ScatterConfiguration.class);
        context.refresh();
        return context;
    }

    @Test
    void defaultsEnabledWithPortDerivedFromServerPort() {
        AnnotationConfigApplicationContext ctx = newContext(Map.of(
                "spring.application.name", "portal-default",
                "server.port", "18080".length() == 5 ? "18080" : "18080"));
        assertTrue(ctx.containsBean("scatter"));
        ScatterConfiguration.ScatterNodeSpec spec =
                ctx.getBean(ScatterConfiguration.ScatterNodeSpec.class);
        assertEquals(18080, spec.serverPort());
        assertEquals(18080 + 12345, spec.port());
    }

    @Test
    void explicitFalseDisablesCompletely() {
        AnnotationConfigApplicationContext ctx = newContext(Map.of(
                "spring.application.name", "portal-off",
                "server.port", "18081",
                "plugin.scatter.enabled", "false"));
        assertFalse(ctx.containsBean("scatter"));
        assertFalse(ctx.containsBean("selfBalanceFilter"));
    }

    @Test
    void outOfRangeDerivedPortFallsBackToValidPort() {
        AnnotationConfigApplicationContext ctx = newContext(Map.of(
                "spring.application.name", "portal-overflow",
                "server.port", "60000"));
        ScatterConfiguration.ScatterNodeSpec spec =
                ctx.getBean(ScatterConfiguration.ScatterNodeSpec.class);
        assertEquals(60000, spec.serverPort());
        assertTrue(spec.port() > 0 && spec.port() <= 65535);
        assertFalse(spec.port() == 60000 + 12345);
    }

    @Test
    void propertiesPrefixAndDefaults() {
        ScatterProperties props = new ScatterProperties();
        assertEquals("plugin.scatter", ScatterProperties.PREFIX);
        assertTrue(props.isEnabled());
        assertEquals("tcp", props.getProtocol());
        assertEquals(0, props.getPort());
        // 2026-12-16 起 management.enabled 缺省 true（显式 false 才零装配）；写端点仍缺省关闭
        assertTrue(props.getManagement().isEnabled());
        assertFalse(props.getManagement().isWriteEnabled());
        assertTrue(props.isForwardStreaming());
        assertFalse(props.getCluster().isEnabled());
        assertEquals(3000L, props.getCluster().getTimeoutMillis());
    }

    @Test
    void binderReadsPluginPrefix() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("bind", Map.of(
                "plugin.scatter.enabled", "false",
                "plugin.scatter.protocol", "udp",
                "plugin.scatter.port", "9700")));
        BindResult<ScatterProperties> result = Binder.get(env).bind(ScatterProperties.PREFIX, ScatterProperties.class);
        assertTrue(result.isBound());
        ScatterProperties props = result.get();
        assertFalse(props.isEnabled());
        assertEquals("udp", props.getProtocol());
        assertEquals(9700, props.getPort());
    }

    @Test
    void dnsPropertiesBindAndDefaults() {
        ScatterProperties defaults = new ScatterProperties();
        assertEquals("jndi", defaults.getDnsResolverName());
        assertEquals(53, defaults.getDnsServerPort());
        assertEquals(30, defaults.getDnsTtl());
        assertNull(defaults.getDnsZone());

        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("dns", Map.of(
                "plugin.scatter.dns-zone", "scatter.local",
                "plugin.scatter.dns-server-address", "10.0.0.10:5353",
                "plugin.scatter.dns-resolver-name", "dnsjava",
                "plugin.scatter.dns-server-name", "dnsjava",
                "plugin.scatter.dns-publisher-name", "cloudflare",
                "plugin.scatter.dns-server-port", "5353",
                "plugin.scatter.dns-ttl", "60")));
        BindResult<ScatterProperties> result = Binder.get(env).bind(ScatterProperties.PREFIX, ScatterProperties.class);
        assertTrue(result.isBound());
        ScatterProperties props = result.get();
        assertEquals("scatter.local", props.getDnsZone());
        assertEquals("10.0.0.10:5353", props.getDnsServerAddress());
        assertEquals("dnsjava", props.getDnsResolverName());
        assertEquals("dnsjava", props.getDnsServerName());
        assertEquals("cloudflare", props.getDnsPublisherName());
        assertEquals(5353, props.getDnsServerPort());
        assertEquals(60, props.getDnsTtl());
    }

    @Test
    void udpRejectsSeedAndSubnet() {
        org.springframework.beans.factory.BeanCreationException seed = assertThrows(
                org.springframework.beans.factory.BeanCreationException.class,
                () -> newContext(Map.of(
                        "spring.application.name", "portal-udp-seed",
                        "server.port", "18091",
                        "plugin.scatter.protocol", "udp",
                        "plugin.scatter.seeds[0]", "127.0.0.1:9700")));
        assertTrue(String.valueOf(seed.getCause()).contains("seeds"),
                "UDP 是广播发现，seeds 必须被拒绝: " + seed.getCause());
        org.springframework.beans.factory.BeanCreationException subnet = assertThrows(
                org.springframework.beans.factory.BeanCreationException.class,
                () -> newContext(Map.of(
                        "spring.application.name", "portal-udp-subnet",
                        "server.port", "18092",
                        "plugin.scatter.protocol", "udp",
                        "plugin.scatter.subnet", "192.168.1.0/24")));
        assertTrue(String.valueOf(subnet.getCause()).contains("subnet"),
                "UDP 不做网段扫描，subnet 必须被拒绝: " + subnet.getCause());
    }

    @Test
    void clusterConfigBindsAndDefaultsOff() {
        ScatterProperties props = new ScatterProperties();
        assertFalse(props.getCluster().isEnabled());
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("cluster", Map.of(
                "plugin.scatter.cluster.enabled", "true",
                "plugin.scatter.cluster.timeout-millis", "4500")));
        BindResult<ScatterProperties> result = Binder.get(env).bind(ScatterProperties.PREFIX, ScatterProperties.class);
        assertTrue(result.isBound());
        assertTrue(result.get().getCluster().isEnabled());
        assertEquals(4500L, result.get().getCluster().getTimeoutMillis());
    }

    @Test
    void managementGating() {
        // 管理装配类本身带 Servlet Web 条件 + enabled 门控：非 Web 上下文里只注册它、不引
        // ScatterConfiguration（避免拉起组网），断言门控Bean 是否出现。
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        context = ctx;
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("mgmt", Map.of(
                "plugin.scatter.management.enabled", "true",
                "plugin.scatter.management.write-enabled", "false")));
        ctx.register(ScatterManagementConfiguration.class);
        ctx.refresh();
        // 非 Servlet Web 上下文：管理面整体不装配（宿主为 Web 时才出现）
        assertFalse(ctx.containsBean("scatterManagementController"));
        assertFalse(ctx.containsBean("scatterAdminController"));
    }

    @Test
    void writeEndpointsRequireWriteEnabled() {
        // 非 Web 上下文里 write-enabled 也不会装配写端点（与 management.enabled 同门）
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        context = ctx;
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("write", Map.of(
                "plugin.scatter.management.enabled", "true",
                "plugin.scatter.management.write-enabled", "true")));
        ctx.register(ScatterManagementConfiguration.class);
        ctx.refresh();
        assertFalse(ctx.containsBean("scatterManagementController"));
        assertFalse(ctx.containsBean("scatterAdminController"));
    }

    @Test
    void syncStateLifecycle() {
        ScatterSyncState state = new ScatterSyncState();
        assertEquals(null, state.current());
        ScatterSyncState.Task first = state.submit();
        assertEquals("RUNNING", first.state());
        assertEquals(-1L, first.discoveryRounds());
        // 运行中重复提交返回同一任务，不新开
        ScatterSyncState.Task again = state.submit();
        assertEquals(first.taskId(), again.taskId());
        state.complete(first.taskId(), 7L);
        ScatterSyncState.Task done = state.current();
        assertEquals("DONE", done.state());
        assertEquals(7L, done.discoveryRounds());
        assertTrue(done.finishedAtMillis() >= done.startedAtMillis());
        // 完成后可新开下一任务
        ScatterSyncState.Task next = state.submit();
        assertTrue(next.taskId() > first.taskId());
        state.fail(next.taskId(), "boom");
        assertEquals("FAILED", state.current().state());
        assertEquals("boom", state.current().error());
    }

    @Test
    void metricsSeriesAndHistoryContracts() {
        ScatterMetrics metrics = new ScatterMetrics();
        metrics.recordForwarded("peer-a", 5L);
        metrics.recordLocal();
        metrics.recordSkipped("sse");
        metrics.recordStreamed();
        metrics.recordStreamBroken();
        ScatterMetrics.ForwardStats snap = metrics.snapshot();
        assertEquals(1L, snap.forwarded());
        assertEquals(1L, snap.local());
        assertEquals(1L, snap.streamed());
        assertEquals(1L, snap.streamBroken());
        assertEquals(1L, snap.skipped());
        assertEquals(60, snap.series().size());
        assertEquals(1L, snap.series().get(59).forwarded());

        metrics.reset();
        ScatterMetrics.ForwardStats cleared = metrics.snapshot();
        assertEquals(0L, cleared.forwarded());
        assertEquals(0L, cleared.streamed());
        assertEquals(0L, cleared.streamBroken());
        assertEquals(0L, cleared.local());
        assertEquals(0L, cleared.skipped());
        assertEquals(0L, cleared.series().get(59).forwarded());

        ScatterMemberEventHistory history = new ScatterMemberEventHistory();
        history.recordAdmin("drain", "accept-admin@127.0.0.1 权重 1.0 -> 0");
        assertEquals(1, history.size());
        ScatterMemberEvent event = history.list(10).get(0);
        assertEquals("admin", event.serviceName());
        assertEquals("admin:drain", event.discovery().getServerId());
        assertEquals("accept-admin@127.0.0.1 权重 1.0 -> 0", event.discovery().getMetadata().get("detail"));
    }
}
