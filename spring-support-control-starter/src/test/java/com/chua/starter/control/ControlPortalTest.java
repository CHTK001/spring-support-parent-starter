package com.chua.starter.control;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.control.configuration.ControlAutoConfiguration;
import com.chua.starter.control.controller.ControlController;
import com.chua.starter.control.properties.ControlProperties;
import com.chua.webrtc.control.ControlService;
import com.chua.webrtc.model.WebRtcPeer;
import com.chua.webrtc.model.WebRtcSession;
import com.chua.webrtc.model.WebRtcSignalingRequest;
import com.chua.webrtc.model.WebRtcSignalingResponse;
import com.chua.webrtc.spi.WebRtcService;
import com.chua.webrtc.spi.media.ScreenCaptureService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static java.lang.reflect.Proxy.newProxyInstance;

/**
 * 远控门户测试：通过 Spring 自动配置与控制器公共入口验证全部行为。
 */
class ControlPortalTest {

    @Test
    void defaultDisabledDoesNotRegisterControlPortal() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder()
                .sources(ControlAutoConfiguration.class)
                .web(WebApplicationType.NONE)
                .run()) {
            assertFalse(context.containsBean("webRtcServer"));
            assertTrue(context.getBeansOfType(ControlController.class).isEmpty());
        }
    }

    @Test
    void enabledWithoutTokenDoesNotRegisterControlPortal() {
        Map<String, Object> properties = new HashMap<>();
        properties.put("control.webrtc.enabled", true);
        properties.put("control.webrtc.token", "");
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", properties));

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder()
                .sources(ControlAutoConfiguration.class)
                .environment(environment)
                .web(WebApplicationType.NONE)
                .run()) {
            assertFalse(context.containsBean("webRtcServer"));
            assertTrue(context.getBeansOfType(ControlController.class).isEmpty());
        }
    }

    @Test
    void enabledWithTokenRegistersControllerAndFailsClosedForAnonymous() {
        Map<String, Object> properties = new HashMap<>();
        properties.put("control.webrtc.enabled", true);
        properties.put("control.webrtc.token", "test-token-1234567890");
        properties.put("control.webrtc.auto-start", false);
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", properties));

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder()
                .sources(ControlAutoConfiguration.class, TestAuthConfiguration.class)
                .environment(environment)
                .web(WebApplicationType.NONE)
                .run()) {
            assertTrue(context.containsBean("webRtcServer"));
            ControlController controller = context.getBean(ControlController.class);
            assertNotNull(controller);

            TestAuthService authService = context.getBean(TestAuthService.class);
            authService.currentUser = null;
            ResponseStatusException anonymous = assertThrows(ResponseStatusException.class,
                    controller::sessions);
            assertEquals(401, anonymous.getStatusCode().value());

            CurrentUser user = new CurrentUser();
            user.setRoles(Set.of("USER"));
            authService.currentUser = user;
            ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                    controller::sessions);
            assertEquals(403, forbidden.getStatusCode().value());

            user.setRoles(Set.of("ADMIN"));
            ReturnResult<?> result = controller.sessions();
            assertEquals("00000", result.getCode());
        }
    }

    @Test
    void configExposesRunningStateOnlyToAdmin() {
        ControlProperties properties = new ControlProperties();
        properties.setToken("config-token");
        properties.setPort(10000);
        FakeWebRtcService service = new FakeWebRtcService();
        TestAuthService authService = new TestAuthService();
        CurrentUser user = new CurrentUser();
        user.setRoles(Set.of("SUPER_ADMIN"));
        authService.currentUser = user;
        ControlController controller = new ControlController(service, properties, providerOf(authService));

        HttpServletRequest request = (HttpServletRequest) newProxyInstance(
                getClass().getClassLoader(),
                new Class[]{HttpServletRequest.class},
                (proxy, method, args) -> {
                    if ("isSecure".equals(method.getName())) {
                        return false;
                    }
                    if ("getServerName".equals(method.getName())) {
                        return "127.0.0.1";
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    if (method.getReturnType() == int.class) {
                        return 0;
                    }
                    return null;
                });

        ReturnResult<Map<String, Object>> result = controller.config(request);
        assertEquals("00000", result.getCode());
        assertEquals(Boolean.FALSE, result.getData().get("running"));
        assertEquals("config-token", result.getData().get("token"));
    }

    private static ObjectProvider<AuthService> providerOf(AuthService authService) {
        return new ObjectProvider<AuthService>() {
            @Override
            public AuthService getObject(Object... args) throws org.springframework.beans.BeansException {
                return authService;
            }

            @Override
            public AuthService getIfAvailable() throws org.springframework.beans.BeansException {
                return authService;
            }

            @Override
            public AuthService getIfUnique() throws org.springframework.beans.BeansException {
                return authService;
            }
        };
    }

    /**
     * 测试用鉴权实现：仅替换当前用户这一外部状态，不模拟产品逻辑。
     */
    static class TestAuthService implements AuthService {

        private CurrentUser currentUser;

        @Override
        public CurrentUser getCurrentUser() {
            return currentUser;
        }
    }

    /**
     * 测试装配：仅提供当前用户替身。
     */
    @Configuration(proxyBeanMethods = false)
    static class TestAuthConfiguration {

        @Bean
        TestAuthService testAuthService() {
            return new TestAuthService();
        }
    }

    /**
     * 最小 WebRtcService 替身：只提供门户断言需要的状态。
     */
    private static class FakeWebRtcService implements WebRtcService {

        @Override
        public String spiName() {
            return "webrtc-test";
        }

        @Override
        public Collection<WebRtcSession> sessions() {
            return List.of();
        }

        @Override
        public Optional<WebRtcSession> session(String sessionId) {
            return Optional.empty();
        }

        @Override
        public WebRtcSession createSession(String sessionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void destroySession(String sessionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<WebRtcPeer> peers(String sessionId) {
            return List.of();
        }

        @Override
        public WebRtcSignalingResponse receiveSignaling(String sessionId, WebRtcSignalingRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isRunning() {
            return false;
        }

        @Override
        public Extensions extensions() {
            throw new UnsupportedOperationException();
        }
    }
}
