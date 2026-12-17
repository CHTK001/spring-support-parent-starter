package com.chua.starter.email.support.mail.tracking;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 邮件阅读回执（追踪像素）配置。
 *
 * <p>发信时在 HTML 正文尾部注入一个 1×1 像素，收件人客户端打开邮件即回访
 * {@code /mail-open/<id>.gif}，据此记录「谁打开了、打开几次、最近一次时间」。
 * 追踪只是辅助信号：很多客户端默认不加载远程图片（如 Gmail 代理、Outlook 拦截），
 * 因此「未打开」不等于「未读」，界面必须如实提示这一点。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@ConfigurationProperties(prefix = "plugin.email.tracking")
public class MailTrackingProperties {

    /**
     * 是否启用阅读回执追踪（缺省开启；关闭后发信不再注入像素、也不再提供服务端端点）。
     *
     * <p>缺少 {@code base-url} 且无法从当前请求推导外部地址时同样不会注入——
     * 生成不出收件人可达的地址就宁可不注入，也不写入一个打不开的链接。</p>
     */
    private boolean enabled = true;

    /**
     * 像素地址的外部基址（如 {@code https://mail.example.com}）。
     *
     * <p>留空时按当前发信请求的 scheme / host / port 推导；反向代理场景建议显式配置，
     * 否则内网 host 会被写进邮件正文、收件人无法访问。</p>
     */
    private String baseUrl = "";

    /**
     * 追踪记录落盘目录（缺省为工作目录下的 {@code data/email-tracking}）。
     */
    private String storeDir = "";

    /**
     * 最多保留多少条追踪记录（超出后淘汰最旧的，避免文件无限增长）。
     */
    private int maxRecords = 2000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getStoreDir() {
        return storeDir;
    }

    public void setStoreDir(String storeDir) {
        this.storeDir = storeDir;
    }

    public int getMaxRecords() {
        return maxRecords;
    }

    public void setMaxRecords(int maxRecords) {
        this.maxRecords = maxRecords;
    }
}
