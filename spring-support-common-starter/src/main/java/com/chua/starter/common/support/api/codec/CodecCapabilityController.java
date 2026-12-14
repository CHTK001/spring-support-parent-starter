package com.chua.starter.common.support.api.codec;

import com.chua.common.support.lang.algorithm.crypto.CodecCapability;
import com.chua.common.support.lang.algorithm.crypto.CodecCapabilityRegistry;
import com.chua.common.support.lang.algorithm.crypto.CodecPrecheck;
import com.chua.common.support.lang.algorithm.crypto.CodecPrecheckResult;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.annotations.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Codec 算法只读管理端点（{@code /v2/codec/**}）。
 *
 * <p>能力清单来自 utils 层 {@link CodecCapabilityRegistry}（方向/密钥形状/前缀/兼容口径）；
 * 预检结论来自 {@link CodecPrecheck} 实跑（构建 + 最小往返）。本端点只读：不切换默认算法、
 * 不轮换密钥、不写任何配置。预检需要密钥材料时（对称口令类）只用宿主显式传入的
 * {@code key} 参数现跑现弃，不落库、不回显；缺密钥时返回 {@code KEY_REQUIRED} 业务错误。</p>
 *
 * <p>读端点与全局口径一致：任意登录用户可读（宿主未装配权限拦截时按登录态放行）。</p>
 */
@Tag(name = "Codec 算法管理")
@RestController
@RequestMapping("/v2/codec")
public class CodecCapabilityController {

    /**
     * 需要口令才能预检的对称类（不在此列的 hex/client-check 直接按能力形状预检）。
     */
    private static final List<String> SECRET_REQUIRED = List.of("aes", "aes-gcm", "des", "sm4");

    /**
     * 算法能力清单（全部已登记算法，每行含方向/密钥形状/前缀/推荐口径）。
     *
     * @return 能力行列表
     */
    @Operation(summary = "算法能力清单")
    @GetMapping("/capabilities")
    public ReturnResult<List<Map<String, Object>>> capabilities() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CodecCapability capability : CodecCapabilityRegistry.all()) {
            rows.add(toRow(capability));
        }
        return ReturnResult.ok(rows);
    }

    /**
     * 单个算法能力行。
     *
     * @param type 类型名或别名
     * @return 能力行；未登记返回业务错误
     */
    @Operation(summary = "单个算法能力")
    @GetMapping("/capabilities/{type}")
    public ReturnResult<Map<String, Object>> capability(
            @Parameter(description = "类型名或别名") @PathVariable String type) {
        CodecCapability capability = CodecCapabilityRegistry.capability(type);
        if (capability == null) {
            return ReturnResult.error("算法未登记: " + type);
        }
        return ReturnResult.ok(toRow(capability));
    }

    /**
     * 算法预检（构建 + 最小往返实跑，不抛 500）。
     *
     * <p>对称口令类必须显式传 {@code key}（现跑现弃）；{@code hex} 无需密钥；
     * {@code keylog} 传角色化密钥串（{@code client:/server:/pair:}）。结论含状态与稳定错误码，
     * 前端按 {@code status} 渲染，禁止按文案猜。</p>
     *
     * @param type 类型名
     * @param key  密钥（可选；对称口令类必填）
     * @return 预检结论（状态/错误码/细节/时间戳）
     */
    @Operation(summary = "算法预检")
    @GetMapping("/precheck/{type}")
    public ReturnResult<Map<String, Object>> precheck(
            @Parameter(description = "类型名或别名") @PathVariable String type,
            @Parameter(description = "密钥（对称口令类必填，现跑现弃）") @RequestParam(required = false) String key) {
        CodecCapability capability = CodecCapabilityRegistry.capability(type);
        if (capability == null) {
            return ReturnResult.error("算法未登记: " + type);
        }
        String canonical = capability.type();
        if (SECRET_REQUIRED.contains(canonical) && (key == null || key.isBlank())) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", canonical);
            row.put("status", "KEY_REQUIRED");
            row.put("errorCode", "CODEC_INVALID_KEY");
            row.put("detail", "该算法预检需要显式密钥（key 参数），端点不回显、不落库");
            row.put("available", false);
            row.put("checkedAtMillis", System.currentTimeMillis());
            return ReturnResult.ok(row);
        }
        CodecPrecheckResult result = CodecPrecheck.check(canonical, key);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("type", result.type());
        row.put("status", result.status().name());
        row.put("errorCode", result.errorCode() == null ? null : result.errorCode().code());
        row.put("detail", result.detail());
        row.put("available", result.available());
        row.put("checkedAtMillis", result.checkedAtMillis());
        return ReturnResult.ok(row);
    }

    private static Map<String, Object> toRow(CodecCapability capability) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("type", capability.type());
        row.put("aliases", capability.aliases());
        row.put("stream", capability.stream());
        row.put("direction", capability.direction().name());
        row.put("keyShape", capability.keyShape());
        row.put("framePrefix", capability.framePrefix());
        row.put("randomIv", capability.randomIv());
        row.put("authenticated", capability.authenticated());
        row.put("legacyRead", capability.legacyRead());
        row.put("requiresHandshake", capability.requiresHandshake());
        row.put("requiresProvider", capability.requiresProvider());
        row.put("recommended", capability.recommended().name());
        row.put("note", capability.note());
        return row;
    }
}
