package com.chua.starter.sso.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.api.annotation.TokenForIgnore;
import com.chua.starter.sso.pojo.LoginResult;
import com.chua.starter.sso.pojo.WechatMiniQrCodeVO;
import com.chua.starter.sso.service.WechatMiniLoginService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 小程序公开登录入口，业务统一由 SSO 编排。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v2/user/third/wechat_mini")
public class WechatMiniQrLoginController {
    private final WechatMiniLoginService service;

    @TokenForIgnore
    @GetMapping("/qrcode")
    public ReturnResult<WechatMiniQrCodeVO> qrcode() {
        return ReturnResult.ok(service.qrcode());
    }

    @TokenForIgnore
    @GetMapping("/qrcode/state")
    public ReturnResult<Map<String, String>> state(@RequestParam String scene) {
        return ReturnResult.ok(service.state(scene));
    }

    @TokenForIgnore
    @PostMapping("/qrcode/confirm")
    public ReturnResult<Boolean> confirm(@RequestParam String scene, @RequestParam String code,
            @RequestParam(required = false) String phoneCode) {
        return service.confirm(scene, code, phoneCode) ? ReturnResult.ok(true)
                : ReturnResult.error("二维码已确认或已失效，请重新扫码");
    }

    @TokenForIgnore
    @PostMapping("/qrcode/exchange")
    public ReturnResult<LoginResult> exchange(@RequestParam String scene,
            HttpServletRequest request, HttpServletResponse response) {
        return service.exchange(scene, request, response);
    }

    @TokenForIgnore
    @PostMapping("/login")
    public ReturnResult<LoginResult> login(@RequestParam String code,
            @RequestParam(required = false) String phoneCode,
            HttpServletRequest request, HttpServletResponse response) {
        return service.login(code, phoneCode, request, response);
    }
}
