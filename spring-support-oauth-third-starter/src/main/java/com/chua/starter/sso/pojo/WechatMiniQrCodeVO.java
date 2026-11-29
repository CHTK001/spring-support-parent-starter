package com.chua.starter.sso.pojo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 微信小程序扫码登录二维码
 *
 * <p>登录页展示 {@code image}（data URL）供用户微信扫码；
 * {@code scene} 作为后续状态轮询与换票的一次性标识，有效期见 {@code expireSeconds}。</p>
 *
 * @param scene         本次扫码登录的场景值（也是轮询键）
 * @param image         小程序码图片，形如 {@code data:image/png;base64,...}
 * @param page          小程序码落地页（未配置时为空串，表示小程序首页）
 * @param envVersion    小程序码打开的小程序版本：release / trial / develop
 * @param expireSeconds 二维码有效期（秒）
 * @author CH
 * @since 4.0.0.51
 */
@Schema(description = "微信小程序扫码登录二维码")
public record WechatMiniQrCodeVO(
        @Schema(description = "扫码登录场景值，用于轮询与换票") String scene,
        @Schema(description = "小程序码图片（data:image/png;base64）") String image,
        @Schema(description = "小程序落地页，空串表示首页") String page,
        @Schema(description = "小程序版本：release/trial/develop") String envVersion,
        @Schema(description = "有效期（秒）") long expireSeconds) {
}
