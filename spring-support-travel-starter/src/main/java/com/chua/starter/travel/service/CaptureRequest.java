package com.chua.starter.travel.service;

import com.chua.travel.spi.CaptureConfig;

import java.util.List;
import java.util.Map;

/**
 * 捕获启动请求（POST {@code /v2/travel/captures/{name}/start} 的绑定对象）。
 *
 * @param jdbcUrl      源库连接串（Redis/文件实现按各自 URL 形态）
 * @param username     用户名
 * @param password     密码
 * @param tables       订阅表清单（{@code 库.表} 或裸表名）
 * @param fromPosition 起始位点（空表示当前位置）
 * @param ttlMillis    记录过期时长（毫秒，0 不过期）
 * @param options      实现专属参数（{@code pk-columns}/{@code interval-ms}/{@code source-id} 等）
 * @author CH
 * @since 4.0.0.53
 */
public record CaptureRequest(String jdbcUrl, String username, String password, List<String> tables,
                             String fromPosition, Long ttlMillis, Map<String, Object> options) {

    /**
     * 转捕获配置。
     *
     * @return 捕获配置
     */
    public CaptureConfig toConfig() {
        return new CaptureConfig(jdbcUrl, username, password,
                tables == null ? null : new java.util.LinkedHashSet<>(tables),
                fromPosition, ttlMillis == null ? 0L : ttlMillis,
                options == null ? Map.of() : options);
    }
}
