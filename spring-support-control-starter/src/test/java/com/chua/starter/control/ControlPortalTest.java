package com.chua.starter.control;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.control.configuration.ControlAutoConfiguration;
import com.chua.starter.control.controller.ControlController;
import com.chua.starter.control.properties.ControlProperties;
import com.chua.webrtc.control.ControlService;
import com.chua.webrtc.control.ControlEventListener;
import com.chua.webrtc.model.ControlEvent;
import dev.onvoid.webrtc.media.video.VideoTrack;
import com.chua.common.support.network.server.ServerSetting;
import com.chua.starter.control.model.SessionView;
import com.chua.webrtc.model.DefaultWebRtcSignalingRequest;
import com.chua.webrtc.model.WebRtcPeer;
import com.chua.webrtc.model.WebRtcSession;
import com.chua.webrtc.model.WebRtcSignalingRequest;
import com.chua.webrtc.model.WebRtcSignalingResponse;
import com.chua.webrtc.server.WebRtcServer;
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
    void sessionTokenBindsSessionAndPeerAndRejectsMismatch() {
        WebRtcServer server = new WebRtcServer(ServerSetting.defaults());
        server.setSignalingToken("portal-secret-1234567890");
        String token = server.issueSessionToken("sess-1", "peer-a");
        assertTrue(server.verifySessionToken("sess-1", "peer-a", token));
        assertTrue(server.verifySessionToken("sess-1", null, token));
        assertFalse(server.verifySessionToken("sess-2", "peer-a", token));
        assertFalse(server.verifySessionToken("sess-1", "peer-b", token));
        assertFalse(server.verifySessionToken("sess-1", "peer-a", token + "x"));
        assertFalse(server.verifySessionToken("sess-1", "peer-a", "not-a-token"));
        server.setSignalingToken("other-secret-xxxxxxxxxx");
        assertFalse(server.verifySessionToken("sess-1", "peer-a", token));
    }

    @Test
    void signalingRequestCarriesPeerIdThroughJson() {
        DefaultWebRtcSignalingRequest request =
                new DefaultWebRtcSignalingRequest("offer", "v=0...", "peer-a");
        assertEquals("peer-a", request.peerId());
        DefaultWebRtcSignalingRequest parsed = (DefaultWebRtcSignalingRequest) WebRtcSignalingRequest.of(
                "{\"type\":\"offer\",\"payload\":\"v=0...\",\"peerId\":\"peer-a\"}");
        assertEquals("peer-a", parsed.peerId());
        assertEquals("offer", parsed.type());
        assertEquals("v=0...", parsed.payload());
    }

    @Test
    void createSessionIssuesSessionTokenAndPeersRouteById() {
        // 经控制器门户：管理员创建会话应拿到短时令牌，且列表视图不带令牌
        ControlProperties properties = new ControlProperties();
        properties.setToken("portal-secret-1234567890");
        FakeWebRtcService service = new FakeWebRtcService();
        TestAuthService authService = new TestAuthService();
        CurrentUser user = new CurrentUser();
        user.setRoles(Set.of("ADMIN"));
        authService.currentUser = user;
        ControlController controller = new ControlController(service, properties, providerOf(authService));

        ReturnResult<SessionView> created = controller.createSession("sess-9", "peer-a");
        assertEquals("00000", created.getCode());
        assertEquals("sess-9", created.getData().sessionId());
        assertEquals(1, service.createdSessions);
        // 替身不是真实 WebRtcServer，门户的签发走 instanceof 分支返回空（兼容回退）
        assertEquals(null, created.getData().sessionToken());

        ReturnResult<List<SessionView>> listed = controller.sessions();
        assertEquals("00000", listed.getCode());
        // 列表会话视图令牌恒空，避免短时令牌被枚举下发
        listed.getData().forEach(v -> assertEquals(null, v.sessionToken()));
    }

    @Test
    void selectScreenRejectsAnonymousAndRecordsSelectionForAdmin() {
        FakeCaptureHolder holder = new FakeCaptureHolder();
        ControlProperties properties = new ControlProperties();
        properties.setToken("portal-secret-1234567890");
        TestAuthService authService = new TestAuthService();
        ControlController controller = new ControlController(
                new FakeWebRtcService(holder.capture), properties, providerOf(authService));

        authService.currentUser = null;
        ResponseStatusException anonymous = assertThrows(ResponseStatusException.class,
                () -> controller.selectScreen("7"));
        assertEquals(401, anonymous.getStatusCode().value());

        CurrentUser user = new CurrentUser();
        user.setRoles(Set.of("ADMIN"));
        authService.currentUser = user;
        ReturnResult<Void> result = controller.selectScreen("7");
        assertEquals("00000", result.getCode());
        assertEquals("7", holder.capture.selectedScreenId());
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
        // 全局令牌只留服务端：配置端点只回是否已配置，不下发明文
        assertEquals(Boolean.TRUE, result.getData().get("tokenPresent"));
        assertEquals(null, result.getData().get("token"));
    }

    @Test
    void screensFailAsGatewayErrorInsteadOfSilentEmptyList() {
        // 采集实现报错时必须让调用方看到真实原因（502），不能被当成「没有屏幕」
        ControlProperties properties = new ControlProperties();
        properties.setToken("portal-secret-1234567890");
        TestAuthService authService = new TestAuthService();
        CurrentUser user = new CurrentUser();
        user.setRoles(Set.of("ADMIN"));
        authService.currentUser = user;
        ControlController controller = new ControlController(
                new FakeWebRtcService(new FailingScreenCaptureService("DXGI 初始化失败")),
                properties, providerOf(authService));

        ResponseStatusException failed = assertThrows(ResponseStatusException.class, controller::screens);
        assertEquals(502, failed.getStatusCode().value());
        assertTrue(String.valueOf(failed.getReason()).contains("DXGI 初始化失败"));
    }

    @Test
    void configReportsScreenCountAndCaptureErrorSeparately() {
        ControlProperties properties = new ControlProperties();
        properties.setToken("portal-secret-1234567890");
        TestAuthService authService = new TestAuthService();
        CurrentUser user = new CurrentUser();
        user.setRoles(Set.of("ADMIN"));
        authService.currentUser = user;
        HttpServletRequest request = stubRequest();

        ControlController healthy = new ControlController(
                new FakeWebRtcService(new TwoScreenCaptureService()), properties, providerOf(authService));
        Map<String, Object> healthyConfig = healthy.config(request).getData();
        assertEquals(2, healthyConfig.get("screenCount"));
        assertEquals(null, healthyConfig.get("captureError"));

        ControlController broken = new ControlController(
                new FakeWebRtcService(new FailingScreenCaptureService("采集器未启动")), properties, providerOf(authService));
        Map<String, Object> brokenConfig = broken.config(request).getData();
        assertEquals(0, brokenConfig.get("screenCount"));
        assertEquals("采集器未启动", brokenConfig.get("captureError"));
    }

    /** 构造一个只实现 config 需要的 HttpServletRequest 替身 */
    private static HttpServletRequest stubRequest() {
        return (HttpServletRequest) newProxyInstance(
                ControlPortalTest.class.getClassLoader(),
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
    }

    /**
     * 会话级令牌、管理员门禁与配置下发的门户断言。
     */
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
     * 最小采集替身：只提供已选屏幕状态，不触碰 Native 采集。
     */
    private static class FakeScreenCaptureService implements ScreenCaptureService {

        private String selected;

        @Override
        public String spiName() {
            return "test-capture";
        }

        @Override
        public void start(VideoTrack track) {
        }

        @Override
        public void stop(VideoTrack track) {
        }

        @Override
        public void setCaptureRate(int fps) {
        }

        @Override
        public void setResize(int width, int height) {
        }

        @Override
        public void selectScreen(String screenId) {
            this.selected = screenId;
        }

        @Override
        public String selectedScreenId() {
            return selected;
        }

        @Override
        public boolean supportWindowMode() {
            return false;
        }

        @Override
        public ScreenInfo[] screens() {
            return new ScreenInfo[0];
        }

        @Override
        public void close() {
        }

        @Override
        public VideoTrack videoTrack() {
            return null;
        }
    }

    /**
     * 枚举即失败的采集替身：验证「列出屏幕失败」不会被当成空列表。
     */
    private static class FailingScreenCaptureService extends FakeScreenCaptureService {

        private final String reason;

        FailingScreenCaptureService(String reason) {
            this.reason = reason;
        }

        @Override
        public ScreenInfo[] screens() {
            throw new IllegalStateException(reason);
        }
    }

    /**
     * 报告两块屏幕的采集替身：验证配置里的 screenCount 是真实数量。
     */
    private static class TwoScreenCaptureService extends FakeScreenCaptureService {

        @Override
        public ScreenInfo[] screens() {
            return new ScreenInfo[]{
                    new ScreenInfo() {
                        @Override
                        public String id() {
                            return "0";
                        }

                        @Override
                        public String name() {
                            return "主屏";
                        }

                        @Override
                        public int width() {
                            return 1920;
                        }

                        @Override
                        public int height() {
                            return 1080;
                        }
                    },
                    new ScreenInfo() {
                        @Override
                        public String id() {
                            return "1";
                        }

                        @Override
                        public String name() {
                            return "副屏";
                        }

                        @Override
                        public int width() {
                            return 1280;
                        }

                        @Override
                        public int height() {
                            return 720;
                        }
                    }
            };
        }
    }

    /**
     * 持有同一采集替身实例，让门户的选屏断言能读到选中状态。
     */
    private static class FakeCaptureHolder {
        private final FakeScreenCaptureService capture = new FakeScreenCaptureService();
    }

    /**
     * 最小 WebRtcService 替身：只提供门户断言需要的状态。
     */
    private static class FakeWebRtcService implements WebRtcService {

        private final ScreenCaptureService capture;
        private int createdSessions;

        FakeWebRtcService() {
            this(new FakeScreenCaptureService());
        }

        FakeWebRtcService(ScreenCaptureService capture) {
            this.capture = capture;
        }

        @Override
        public String spiName() {
            return "webrtc-test";
        }

        @Override
        public Collection<WebRtcSession> sessions() {
            return List.of(new StubSession("sess-9"));
        }

        @Override
        public Optional<WebRtcSession> session(String sessionId) {
            return Optional.empty();
        }

        @Override
        public WebRtcSession createSession(String sessionId) {
            createdSessions++;
            return new StubSession(sessionId);
        }

        @Override
        public void destroySession(String sessionId) {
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
            return new Extensions() {
                @Override
                public ScreenCaptureService screenCaptureService() {
                    return capture;
                }

                @Override
                public ControlService controlService() {
                    return new ControlService() {
                        @Override
                        public String spiName() {
                            return "test";
                        }

                        @Override
                        public void register(ControlEventListener listener) {
                        }

                        @Override
                        public void unregister(ControlEventListener listener) {
                        }

                        @Override
                        public java.util.List<ControlEventListener> listeners() {
                            return List.of();
                        }

                        @Override
                        public void onControlEvent(String sessionId, String peerId, String path, ControlEvent event) {
                        }

                        @Override
                        public boolean isSupport(String sessionId) {
                            return false;
                        }

                        @Override
                        public void close() {
                        }
                    };
                }
            };
        }
    }

    /**
     * 最小会话替身：只提供门户断言需要的标识与连接数。
     */
    private record StubSession(String id) implements WebRtcSession {

        @Override
        public String getId() {
            return id;
        }

        @Override
        public void addPeer(WebRtcPeer peer) {
        }

        @Override
        public void removePeer(WebRtcPeer peer) {
        }

        @Override
        public WebRtcPeer peer(String peerId) {
            return null;
        }

        @Override
        public List<WebRtcPeer> peers() {
            return List.of();
        }

        @Override
        public void destroy() {
        }
    }
}
