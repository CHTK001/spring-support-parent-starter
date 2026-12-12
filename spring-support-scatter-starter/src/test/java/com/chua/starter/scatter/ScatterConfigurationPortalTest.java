package com.chua.starter.scatter;

import com.chua.common.support.scatter.Scatter;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration;
import com.chua.starter.scatter.support.properties.ScatterProperties;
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
}
