package com.chua.starter.support.support;

import com.chua.common.support.lang.script.marker.ScriptMarker;
import com.chua.common.support.network.server.impl.JdkTcpServer;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.support.support.config.SupportAutoConfiguration;
import com.chua.starter.support.support.config.SupportProperties;
import com.chua.support.support.SupportKeyPairs;
import com.chua.support.support.client.SupportObjectClient;
import com.chua.support.support.client.SupportObjectHolder;
import com.chua.support.support.spi.SupportUpdateListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spring 侧门户测试：真实上下文装配 Server + Client + Holder 注册表，
 * 经 keylog 回环链路断言对象真的建成且可调用。
 *
 * <p>不用 spring-boot-starter-test 的 ApplicationContextRunner：离线仓未缓存
 * Boot 4.1.2 的 spring-boot-test 4.1.2，普通 SpringApplication 上下文同样真实。</p>
 */
class SupportContextPortalTest {

    private static final String OBJECT_ID = "spring.portal";
    private static final String SOURCE = """
            public class PortalGreeter {
                public String greet() { return "hello-spring"; }
            }
            """;

    private static final AtomicInteger UPDATED_COUNT = new AtomicInteger();

    private ConfigurableApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    private String callGreet(Object instance) throws Exception {
        Method method = instance.getClass().getMethod("greet");
        return String.valueOf(method.invoke(instance));
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    static final java.util.List<String> FAILURES = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** 测试宿主侧补注册一个更新监听计数（证明监听链路真的触发）。 */
    @Configuration(proxyBeanMethods = false)
    static class ProbeConfig {
        @Bean
        SupportUpdateListener probeListener() {
            return new SupportUpdateListener() {
                @Override
                public void onUpdated(String objectId, long version, Object instance) {
                    UPDATED_COUNT.incrementAndGet();
                }

                @Override
                public void onFailed(String objectId, long version, Throwable throwable) {
                    FAILURES.add(objectId + ":" + version + ":" + throwable);
                }
            };
        }
    }

    @Test
    void contextAssemblesServerClientAndBuildsObject() throws Exception {
        ScriptMarker probe = ServiceProvider.of(ScriptMarker.class).getExtension("dynamic");
        org.junit.jupiter.api.Assumptions.assumeTrue(probe != null,
                "classpath 无 dynamic 标记器(asm-starter)，本上下文测试跳过");

        UPDATED_COUNT.set(0);
        FAILURES.clear();
        SupportKeyPairs.KeyPair pair = SupportKeyPairs.generate();
        int port = freePort();
        Properties props = new Properties();
        props.setProperty("plugin.support.enabled", "true");
        props.setProperty("plugin.support.server.enabled", "true");
        props.setProperty("plugin.support.server.host", "127.0.0.1");
        props.setProperty("plugin.support.server.port", String.valueOf(port));
        props.setProperty("plugin.support.server.private-key-hex", pair.privateKeyHex());
        props.setProperty("plugin.support.server.manifest-sign-secret", "spring-sign-secret");
        props.setProperty("plugin.support.server.app-keys[portal-app]", "spring-secret");
        props.setProperty("plugin.support.server.sources-base64[" + OBJECT_ID + "]",
                java.util.Base64.getEncoder().encodeToString(SOURCE.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        props.setProperty("plugin.support.client.enabled", "true");
        props.setProperty("plugin.support.client.host", "127.0.0.1");
        props.setProperty("plugin.support.client.port", String.valueOf(port));
        props.setProperty("plugin.support.client.app-key", "portal-app");
        props.setProperty("plugin.support.client.secret", "spring-secret");
        props.setProperty("plugin.support.client.manifest-verify-secret", "spring-sign-secret");
        props.setProperty("plugin.support.client.public-key-binding", pair.publicKeyHex());
        props.setProperty("plugin.support.client.interval-millis", "200");
        props.setProperty("plugin.support.client.initial-delay-millis", "100");
        props.setProperty("plugin.support.client.registrations[0].object-id", OBJECT_ID);
        props.setProperty("plugin.support.client.registrations[0].marker", "dynamic");

        context = new SpringApplicationBuilder(SupportAutoConfiguration.class, ProbeConfig.class)
                .web(WebApplicationType.NONE)
                .properties(props)
                .run();

        JdkTcpServer server = context.getBean(JdkTcpServer.class);
        assertEquals(port, server.getPort(), "服务端应已在配置端口监听");
        SupportObjectClient client = context.getBean(SupportObjectClient.class);
        assertNotNull(client, "客户端 Bean 应存在");

        @SuppressWarnings("unchecked")
        Map<String, SupportObjectHolder> holders = (Map<String, SupportObjectHolder>) context.getBean("supportObjectHolders");
        assertTrue(holders.containsKey(OBJECT_ID), "注册表应含登记对象: " + holders.keySet());

        SupportProperties properties = context.getBean(SupportProperties.class);
        assertEquals("spring-secret", properties.getServer().getAppKeys().get("portal-app"));
        assertEquals(OBJECT_ID, properties.getClient().getRegistrations().get(0).getObjectId());

        // 定时轮询之外立刻手动拉一轮：把失败原因收进 FAILURES，避免只看超时。
        // 冷启动编译慢时手动拉取可能落在单飞窗口内被跳过，故在窗口内有界重试。
        client.pollOnce();
        long deadline = System.currentTimeMillis() + 10_000;
        while (client.get(OBJECT_ID) == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(200);
            client.pollOnce();
        }
        Object instance = client.get(OBJECT_ID);
        assertNotNull(instance, "上下文定时拉取应在窗口内建对象，失败原因=" + FAILURES);
        assertEquals("hello-spring", callGreet(instance));
        assertEquals(1, client.currentVersion(OBJECT_ID));
        assertTrue(UPDATED_COUNT.get() >= 1, "更新监听应至少触发一次，实际=" + UPDATED_COUNT.get());
        assertTrue(holders.get(OBJECT_ID).get() == instance, "注册表 Holder 应持有同一实例");
    }

    @Test
    void plaintextServerIsRejectedByDefault() {
        Properties props = new Properties();
        props.setProperty("plugin.support.enabled", "true");
        props.setProperty("plugin.support.server.enabled", "true");
        props.setProperty("plugin.support.server.host", "127.0.0.1");
        props.setProperty("plugin.support.server.port", "0");
        props.setProperty("plugin.support.client.enabled", "false");
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () ->
                new SpringApplicationBuilder(SupportAutoConfiguration.class)
                        .web(WebApplicationType.NONE)
                        .properties(props)
                        .run());
    }

    @Test
    void disabledContextAssemblesNothing() {
        Properties props = new Properties();
        props.setProperty("plugin.support.enabled", "false");
        ConfigurableApplicationContext disabled = new SpringApplicationBuilder(SupportAutoConfiguration.class)
                .web(WebApplicationType.NONE)
                .properties(props)
                .run();
        try {
            assertTrue(disabled.getBeansOfType(JdkTcpServer.class).isEmpty());
            assertTrue(disabled.getBeansOfType(SupportObjectClient.class).isEmpty());
        } finally {
            disabled.close();
        }
    }
}
