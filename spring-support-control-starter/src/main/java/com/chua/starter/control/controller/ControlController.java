package com.chua.starter.control.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.control.model.ScreenView;
import com.chua.starter.control.model.SessionView;
import com.chua.starter.control.properties.ControlProperties;
import com.chua.webrtc.model.WebRtcSession;
import com.chua.webrtc.server.WebRtcServer;
import com.chua.webrtc.spi.WebRtcService;
import com.chua.webrtc.spi.media.ScreenCaptureService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * WebRTC 远程控制 REST 接口。
 *
 * <p>为前端（{@code @pages/control}）提供设备/会话管理与桌面源查询能力。
 * 真正的媒体流与键鼠控制走 WebSocket 信令 + DataChannel，本接口只做辅助管理：</p>
 * <ul>
 *   <li>{@code GET  /control/sessions} — 活跃会话列表</li>
 *   <li>{@code POST /control/session/create} — 创建会话并签发会话级短时令牌</li>
 *   <li>{@code DELETE /control/session/destroy/{sessionId}} — 销毁会话</li>
 *   <li>{@code GET  /control/screens} — 桌面采集源列表</li>
 *   <li>{@code POST /control/screens/{screenId}/select} — 选择要采集的屏幕</li>
 *   <li>{@code GET  /control/config} — 信令地址、ICE 配置与运行状态</li>
 * </ul>
 *
 * <p>全部接口要求当前用户具备 {@code ADMIN} 或 {@code SUPER_ADMIN} 角色；
 * 键鼠事件只走 WebRTC DataChannel，不再提供 REST 直达注入通道。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/control")
public class ControlController {

    /**
     * WebRTC 服务契约（实现类为 WebRtcServer 时才提供信令路径常量）
     */
    private final WebRtcService webRtcService;

    /**
     * 远程控制配置
     */
    private final ControlProperties properties;

    /**
     * 当前认证服务提供者；宿主未装配鉴权时取不到实例，控制器 fail-closed
     */
    private final ObjectProvider<AuthService> authServiceProvider;

    /**
     * 创建远控 REST 控制器。
     *
     * @param webRtcService        WebRTC 服务契约
     * @param properties           远程控制配置
     * @param authServiceProvider  当前认证服务提供者
     */
    public ControlController(WebRtcService webRtcService,
                             ControlProperties properties,
                             ObjectProvider<AuthService> authServiceProvider) {
        this.webRtcService = webRtcService;
        this.properties = properties;
        this.authServiceProvider = authServiceProvider;
    }

    /**
     * 要求当前用户为管理员，否则拒绝访问。
     *
     * <p>远控可读取桌面并注入键鼠，只对管理员开放。宿主未装配
     * {@code AuthService}、当前用户为空或角色不含 {@code ADMIN}/{@code SUPER_ADMIN}
     * 时一律拒绝，不降级放行。</p>
     */
    private void requireAdmin() {
        AuthService authService = authServiceProvider.getIfAvailable();
        CurrentUser currentUser = authService == null ? null : authService.getCurrentUser();
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "远程控制接口需要管理员登录");
        }
        Set<String> roles = currentUser.getRoles();
        boolean admin = roles != null
                && (roles.contains("ADMIN") || roles.contains("SUPER_ADMIN")
                || roles.stream().anyMatch(r -> r != null && r.equalsIgnoreCase("ADMIN"))
                || roles.stream().anyMatch(r -> r != null && r.equalsIgnoreCase("SUPER_ADMIN")));
        if (!admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "远程控制接口仅管理员可访问");
        }
    }

    /**
     * 获取活跃会话。
     *
     * @return 会话列表
     */
    @GetMapping("/sessions")
    public ReturnResult<List<SessionView>> sessions() {
        requireAdmin();
        List<SessionView> views = webRtcService.sessions().stream()
                .map(this::toSessionView)
                .toList();
        return ReturnResult.ok(views);
    }

    /**
     * 创建远控会话。
     *
     * @param sessionId 会话 ID
     * @return 会话视图
     */
    @PostMapping("/session/create")
    public ReturnResult<SessionView> createSession(@RequestParam String sessionId,
                                                   @RequestParam(required = false) String peerId) {
        requireAdmin();
        String normalizedSessionId = requireSessionId(sessionId);
        String normalizedPeerId = peerId == null || peerId.isBlank() ? null : peerId.trim();
        WebRtcSession session = webRtcService.createSession(normalizedSessionId);
        log.info("[webrtc] 创建远控会话: session={} peer={}", normalizedSessionId, normalizedPeerId);
        SessionView view = toSessionView(session);
        // 绑定会话签发短时令牌：原文只随本已鉴权创建响应下发一次（列表恒空，禁入日志）
        String sessionToken = issueSessionToken(normalizedSessionId, normalizedPeerId);
        return ReturnResult.ok(new SessionView(
                view.sessionId(), view.peerCount(), view.capturing(), sessionToken));
    }

    /**
     * 销毁远控会话。
     *
     * @param sessionId 会话 ID
     * @return 空响应
     */
    @DeleteMapping("/session/destroy/{sessionId}")
    public ReturnResult<Void> destroySession(@PathVariable String sessionId) {
        requireAdmin();
        String normalizedSessionId = requireSessionId(sessionId);
        webRtcService.destroySession(normalizedSessionId);
        log.info("[webrtc] 销毁远控会话: {}", normalizedSessionId);
        return ReturnResult.ok();
    }

    /**
     * 查询可采集的桌面源。
     *
     * @return 屏幕列表
     */
    @GetMapping("/screens")
    public ReturnResult<List<ScreenView>> screens() {
        requireAdmin();
        try {
            ScreenCaptureService capture = webRtcService.extensions().screenCaptureService();
            ScreenCaptureService.ScreenInfo[] screens = capture.screens();
            if (screens == null) {
                return ReturnResult.ok(Collections.emptyList());
            }
            List<ScreenView> views = Arrays.stream(screens)
                    .map(s -> new ScreenView(s.id(), s.name(), s.width(), s.height()))
                    .toList();
            return ReturnResult.ok(views);
        } catch (Exception e) {
            // 「列不出屏幕」与「确实没有屏幕」是两件事：前者必须让调用方看到真实原因，
            // 否则前端只能显示空列表，用户会去查屏幕设置而不是查采集服务。
            log.warn("[webrtc] 枚举桌面源失败: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "桌面采集源枚举失败：" + describeCaptureFailure(e));
        }
    }

    /**
     * 把采集异常翻译成一句可读原因（不泄露堆栈与内部类名细节）。
     *
     * @param e 采集抛出的异常
     * @return 可读原因
     */
    private static String describeCaptureFailure(Throwable e) {
        String message = e.getMessage();
        if (message != null && !message.isBlank()) {
            return message;
        }
        String type = e.getClass().getSimpleName();
        return type.isEmpty() ? "采集实现未就绪" : type;
    }

    /**
     * 选择要采集的屏幕（全局生效，下一次采集启动或已在采时立即切换）。
     *
     * @param screenId 屏幕 ID（{@code GET /control/screens} 返回值）
     * @return 空响应
     */
    @PostMapping("/screens/{screenId}/select")
    public ReturnResult<Void> selectScreen(@PathVariable String screenId) {
        requireAdmin();
        if (screenId == null || screenId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "屏幕 ID 不能为空");
        }
        try {
            webRtcService.extensions().screenCaptureService().selectScreen(screenId.trim());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        log.info("[webrtc] 切换桌面采集源: {}", screenId);
        return ReturnResult.ok();
    }

    /**
     * 获取信令服务配置。
     *
     * <p>wsUrl 的 host 取当前请求的 Host（不能用监听地址 0.0.0.0），端口取信令端口；
     * 全局令牌只留服务端作签发密钥，本端点只回是否已配置，会话级短时令牌由
     * {@code POST /control/session/create} 单独签发，页面连接时拼到 ws 地址上。</p>
     *
     * @param request 当前请求
     * @return 配置信息
     */
    @GetMapping("/config")
    public ReturnResult<Map<String, Object>> config(HttpServletRequest request) {
        requireAdmin();
        String scheme = request.isSecure() ? "wss" : "ws";
        String wsUrl = scheme + "://" + request.getServerName() + ":" + properties.getPort()
                + WebRtcServer.SIGNALING_PATH;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("host", properties.getHost());
        result.put("port", properties.getPort());
        result.put("path", WebRtcServer.SIGNALING_PATH);
        result.put("wsUrl", wsUrl);
        result.put("tokenPresent", properties.getToken() != null && !properties.getToken().isBlank());
        result.put("frameRate", properties.getFrameRate());
        result.put("width", properties.getWidth());
        result.put("height", properties.getHeight());
        result.put("running", webRtcService.isRunning());
        result.put("iceServers", properties.getIceServers() == null ? List.of() : properties.getIceServers());
        // 采集侧诊断：屏幕数量与失败原因分开给出，前端据此区分「无采集实现」与「枚举报错」，
        // 不再用同一句空态文案盖住两种完全不同的处理路径。
        int screenCount = 0;
        String captureError = null;
        String selected = null;
        try {
            ScreenCaptureService capture = webRtcService.extensions().screenCaptureService();
            ScreenCaptureService.ScreenInfo[] screens = capture.screens();
            screenCount = screens == null ? 0 : screens.length;
            selected = capture.selectedScreenId();
        } catch (Exception e) {
            captureError = describeCaptureFailure(e);
            log.warn("[webrtc] 采集诊断失败: {}", captureError);
        }
        result.put("screenCount", screenCount);
        result.put("captureError", captureError);
        result.put("selectedScreenId", selected);
        return ReturnResult.ok(result);
    }

    /**
     * 校验并归一会话 ID。
     *
     * @param sessionId 原始会话 ID
     * @return 归一后的会话 ID
     */
    private static String requireSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "远控会话 ID 不能为空");
        }
        return sessionId.trim();
    }

    /**
     * 会话 → 视图
     *
     * @param session 会话
     * @return 视图
     */
    private SessionView toSessionView(WebRtcSession session) {
        var peers = session.peers();
        // 采集态只按本会话已连接端判定，不借全局视频轨道冒充单会话状态
        boolean capturing = peers.stream().anyMatch(peer -> peer != null && peer.isConnected());
        return new SessionView(session.getId(), peers.size(), capturing, null);
    }

    /**
     * 为会话签发短时令牌；非默认实现（自定义 WebRtcService）不签发时返回 null。
     *
     * @param sessionId 会话 ID
     * @param peerId    Peer 标识，可为空
     * @return 短时令牌，无法签发时为空
     */
    private String issueSessionToken(String sessionId, String peerId) {
        if (webRtcService instanceof WebRtcServer server) {
            try {
                return server.issueSessionToken(sessionId, peerId);
            } catch (RuntimeException e) {
                log.warn("[webrtc] 签发会话令牌失败 session={}: {}", sessionId, e.getMessage());
            }
        }
        return null;
    }
}
