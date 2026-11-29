package com.chua.starter.sso.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.utils.DigestUtils;
import com.chua.starter.entity.system.SysUser;
import com.chua.starter.sso.pojo.LoginResult;
import com.chua.starter.sso.pojo.WechatMiniQrCodeVO;
import com.chua.starter.sso.properties.WechatMiniProperties;
import com.chua.starter.sso.support.SsoTicketStore;
import com.chua.starter.sso.support.ThirdPartyCallbackSupport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

/** 微信请求、扫码状态与登录编排；不持有宿主账号表或令牌实现。 */
@Service
@RequiredArgsConstructor
public class WechatMiniLoginService {
    private static final String BASE = "https://api.weixin.qq.com";
    private static final String SCENE_PREFIX = "sso:mini:scene:";
    private static final Duration TTL = Duration.ofMinutes(5);
    private final WechatMiniProperties properties;
    private final SsoSettingService settings;
    private final SsoTicketStore tickets;
    private final MiniAppIdentityService identities;
    private final ThirdPartyLoginOrchestrator logins;

    /** 创建随机场景；只有成功获取图片后才登记可用场景。 */
    public WechatMiniQrCodeVO qrcode() {
        var credential = credential();
        String scene = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        JSONObject body = new JSONObject();
        body.put("scene", scene);
        body.put("page", properties.page());
        body.put("env_version", properties.envVersion());
        body.put("check_path", true);
        body.put("width", properties.qrCodeWidth());
        ClientResponse response = HttpClientFactory.of(BASE).path("/wxa/getwxacodeunlimit")
                .query("access_token", accessToken(credential)).connectTimeout(5000).readTimeout(10000)
                .json().body(body.toJSONString()).post();
        byte[] image = checked(response).getBody();
        // 微信成功响应为 PNG；JSON 错误体绝不能作为图片返回。
        if (image == null || image.length < 8 || image[0] != (byte) 0x89
                || image[1] != 'P' || image[2] != 'N' || image[3] != 'G') {
            throw new IllegalStateException("微信未返回小程序码，请检查应用和页面配置");
        }
        Scene waiting = new Scene("WAITING", credential.clientId(), "", "", System.currentTimeMillis() + TTL.toMillis());
        if (!tickets.engine().compareAndSet(SCENE_PREFIX + scene, null, JSON.toJSONString(waiting), TTL)) {
            throw new IllegalStateException("扫码场景创建失败，请重试");
        }
        return new WechatMiniQrCodeVO(scene, "data:image/png;base64," + Base64.getEncoder().encodeToString(image),
                properties.page(), properties.envVersion(), TTL.toSeconds());
    }

    /** @return 过期或已核销场景不暴露身份信息。 */
    public Map<String, String> state(String scene) {
        Scene value = readScene(scene);
        return Map.of("status", value == null ? "EXPIRED" : value.status());
    }

    /** 微信身份确认只允许 WAITING 到 CONFIRMED 一次，不能覆盖先前确认。 */
    public boolean confirm(String scene, String code, String phoneCode) {
        String key = sceneKey(scene);
        var engine = tickets.engine();
        String raw = engine.get(key);
        Scene waiting = raw == null ? null : JSON.parseObject(raw, Scene.class);
        if (waiting == null || !"WAITING".equals(waiting.status()) || waiting.expiresAt() <= System.currentTimeMillis()) {
            throw new IllegalArgumentException("二维码已确认或已失效，请重新扫码");
        }
        var credential = credential();
        if (!credential.clientId().equals(waiting.appId())) {
            throw new IllegalArgumentException("小程序配置已变更，请重新扫码");
        }
        String openid = openid(credential, code);
        String phone = phone(credential, phoneCode);
        Scene confirmed = new Scene("CONFIRMED", waiting.appId(), openid, phone, waiting.expiresAt());
        return engine.compareAndSet(key, raw, JSON.toJSONString(confirmed), null);
    }

    /** 先原子核销，后关联账号并进入统一认证策略。 */
    public ReturnResult<LoginResult> exchange(String scene, HttpServletRequest request, HttpServletResponse response) {
        String key = sceneKey(scene);
        var engine = tickets.engine();
        String raw = engine.get(key);
        Scene value = raw == null ? null : JSON.parseObject(raw, Scene.class);
        if (value == null || !"CONFIRMED".equals(value.status()) || value.expiresAt() <= System.currentTimeMillis()
                || !credential().clientId().equals(value.appId()) || !engine.compareAndSet(key, raw, null, null)) {
            return ReturnResult.error("扫码尚未确认或二维码已失效");
        }
        return issue(value.openid(), value.phone(), request, response);
    }

    /** 小程序直接登录也经过同一身份事务与二次认证策略。 */
    public ReturnResult<LoginResult> login(String code, String phoneCode,
            HttpServletRequest request, HttpServletResponse response) {
        var credential = credential();
        return issue(openid(credential, code), phone(credential, phoneCode), request, response);
    }

    private ReturnResult<LoginResult> issue(String openid, String phone,
            HttpServletRequest request, HttpServletResponse response) {
        if (request.getParameter("tenantId") != null || request.getParameter("tenantCode") != null) {
            return ReturnResult.error("小程序暂不支持租户登录");
        }
        SysUser user = identities.resolve(openid, phone, request);
        var result = logins.issueThirdPartyToken(user.getSysUserId(), "wechat_mini", request);
        return ThirdPartyCallbackSupport.hasLoginOutcome(result)
                ? ReturnResult.ok(logins.toLoginResult(result, response)) : ReturnResult.error("小程序登录未通过");
    }

    private SsoSettingService.MiniAppCredential credential() {
        var value = settings.miniAppCredential();
        if (value == null) {
            value = new SsoSettingService.MiniAppCredential(properties.enabled(), properties.clientId(), properties.clientSecret());
        }
        if (!value.enabled() || value.clientId() == null || value.clientId().isBlank()
                || value.clientSecret() == null || value.clientSecret().isBlank()) {
            throw new IllegalStateException("微信小程序登录未启用或未配置");
        }
        return value;
    }

    private String openid(SsoSettingService.MiniAppCredential credential, String code) {
        if (code == null || code.isBlank() || code.length() > 512) {
            throw new IllegalArgumentException("缺少有效的微信授权码");
        }
        JSONObject json = json(HttpClientFactory.of(BASE).path("/sns/jscode2session")
                .query("appid", credential.clientId()).query("secret", credential.clientSecret())
                .query("js_code", code).query("grant_type", "authorization_code")
                .connectTimeout(5000).readTimeout(10000).get());
        String openid = json.getString("openid");
        if (openid == null || openid.isBlank()) {
            throw new IllegalArgumentException("微信授权码无效，请重新授权");
        }
        return openid;
    }

    private String phone(SsoSettingService.MiniAppCredential credential, String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        if (code.length() > 512) {
            throw new IllegalArgumentException("手机号授权码不正确");
        }
        JSONObject json = json(HttpClientFactory.of(BASE).path("/wxa/business/getuserphonenumber")
                .query("access_token", accessToken(credential)).connectTimeout(5000).readTimeout(10000)
                .json().body(JSON.toJSONString(Map.of("code", code))).post());
        JSONObject info = json.getJSONObject("phone_info");
        if (info == null || !"86".equals(info.getString("countryCode"))
                || info.getString("purePhoneNumber") == null
                || !info.getString("purePhoneNumber").matches("1[3-9]\\d{9}")) {
            throw new IllegalArgumentException("微信未返回有效的中国大陆手机号");
        }
        return info.getString("purePhoneNumber");
    }

    private String accessToken(SsoSettingService.MiniAppCredential credential) {
        String key = "sso:mini:access:" + DigestUtils.sha256(credential.clientId() + ":" + credential.clientSecret());
        var engine = tickets.engine();
        String cached = engine.get(key);
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        JSONObject json = json(HttpClientFactory.of(BASE).path("/cgi-bin/token")
                .query("grant_type", "client_credential").query("appid", credential.clientId())
                .query("secret", credential.clientSecret()).connectTimeout(5000).readTimeout(10000).get());
        String token = json.getString("access_token");
        Long seconds = json.getLong("expires_in");
        if (token == null || token.isBlank() || seconds == null || seconds <= 300) {
            throw new IllegalStateException("微信凭据获取失败，请检查应用配置");
        }
        engine.put(key, token, Duration.ofSeconds(seconds - 300));
        return token;
    }

    private static ClientResponse checked(ClientResponse response) {
        if (response == null || response.getStatusCode() != 200) {
            throw new IllegalStateException("微信服务请求未成功，请稍后重试");
        }
        return response;
    }

    private static JSONObject json(ClientResponse response) {
        JSONObject json = JSON.parseObject(checked(response).getBodyString());
        if (json == null || json.getIntValue("errcode") != 0) {
            throw new IllegalStateException("微信授权未通过，请重新授权或检查应用配置");
        }
        return json;
    }

    private Scene readScene(String scene) {
        if (scene == null || !scene.matches("[0-9a-f]{24}")) {
            return null;
        }
        String raw = tickets.engine().get(SCENE_PREFIX + scene);
        Scene value = raw == null ? null : JSON.parseObject(raw, Scene.class);
        return value != null && value.expiresAt() > System.currentTimeMillis() ? value : null;
    }

    private static String sceneKey(String scene) {
        if (scene == null || !scene.matches("[0-9a-f]{24}")) {
            throw new IllegalArgumentException("扫码场景值不正确");
        }
        return SCENE_PREFIX + scene;
    }

    /** 同一个值内保存状态和身份，避免跨键读到不一致的确认结果。 */
    private record Scene(String status, String appId, String openid, String phone, long expiresAt) {
    }
}
