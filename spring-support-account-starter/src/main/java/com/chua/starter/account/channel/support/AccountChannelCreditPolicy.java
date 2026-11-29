package com.chua.starter.account.channel.support;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.store.SysAccountChannel;
import java.net.URI;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 渠道官方余额族的配置规则，保存及余额展示共用同一分类。
 * @author CH
 */
public final class AccountChannelCreditPolicy {
    private AccountChannelCreditPolicy() { }

    /**
     * 判断 GitHub Copilot 官方站点，保留平台别名及域名后缀的原判定口径。
     * @param entity 渠道实体
     * @return 是否为 Copilot 站点
     */
    public static boolean isCopilotProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null
                ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("github-copilot".equals(platform) || "copilot".equals(platform)) {
            return true;
        }
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("githubcopilot.com");
    }

    /** @return 是否为百炼官方余额族 */
    public static boolean isAliyunBailianProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("aliyun-bailian".equals(platform) || "dashscope".equals(platform) || "bailian".equals(platform)
                || "qwen".equals(platform) || "tongyi".equals(platform) || "aliyun".equals(platform)
                || "alibaba".equals(platform) || "alibaba-coding-plan-cn".equals(platform)
                || "alibaba-coding-plan".equals(platform) || "alibaba-token-plan-cn".equals(platform)
                || "alibaba-token-plan".equals(platform)) return true;
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("aliyuncs.com");
    }

    /** @return 是否为七牛官方余额族 */
    public static boolean isQiniuProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("qiniu".equals(platform) || "qiniu-ai".equals(platform)) return true;
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("qiniu.com") || host.endsWith("qnaigc.com"));
    }

    /** @return 是否为百度千帆官方余额族 */
    public static boolean isQianfanProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if ("qianfan".equals(platform) || "qianfan-coding-plan".equals(platform)) return true;
        String host = hostOf(entity.getBaseUrl());
        return host != null && host.endsWith("baidubce.com");
    }

    /** @return 是否为火山方舟官方余额族 */
    public static boolean isDoubaoProvider(SysAccountChannel entity) {
        String platform = entity.getPlatform() == null ? "" : entity.getPlatform().trim().toLowerCase(Locale.ROOT);
        if (platform.contains("doubao") || platform.startsWith("volcengine")
                || "ark".equals(platform) || platform.startsWith("ark-")) return true;
        String host = hostOf(entity.getBaseUrl());
        return host != null && (host.endsWith("volces.com") || host.endsWith("volcengine.com"));
    }

    /** @return 是否锁定厂商官方余额查询口径 */
    public static boolean isCreditKindLockedProvider(SysAccountChannel entity) {
        return isAliyunBailianProvider(entity) || isDoubaoProvider(entity)
                || isQianfanProvider(entity) || isQiniuProvider(entity);
    }

    /**
     * 删除锁定族的自定义余额口径，保留原有的厂商回退链。
     * @param entity 渠道实体
     */
    public static void stripLockedCreditKind(SysAccountChannel entity) {
        if (entity == null || !isCreditKindLockedProvider(entity)) return;
        Map<String, Object> extra = entity.getExtra();
        if (CollectionUtils.isEmpty(extra) || !extra.containsKey("credit_kind")) return;
        try {
            extra.remove("credit_kind");
        } catch (UnsupportedOperationException e) {
            Map<String, Object> copy = new HashMap<>(extra);
            copy.remove("credit_kind");
            entity.setExtra(copy);
        }
    }

    /** 沿用地址缺失、非法和小写域名的原分类口径。 */
    private static String hostOf(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
