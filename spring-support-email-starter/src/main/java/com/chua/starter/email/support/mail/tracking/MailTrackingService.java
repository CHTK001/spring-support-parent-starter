package com.chua.starter.email.support.mail.tracking;

import com.chua.starter.email.support.mail.MailboxAccountView;
import com.chua.starter.email.support.mail.MailboxSendRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * 邮件阅读回执（追踪像素）服务。
 *
 * <p><b>能力边界</b>：只在发信时往 HTML 正文尾部追加一个 1×1 像素，收件人客户端加载图片
 * 时回访 {@code /mail-open/<id>.gif}，据此记录打开次数与最近打开时间。很多客户端默认不加载
 * 远程图片或走图片代理，所以「没有记录」不能断言「没读」，界面必须如实提示。</p>
 *
 * <p><b>地址口径</b>：像素地址由 {@code plugin.email.tracking.base-url} 决定；未配置时按
 * 当前发信请求推导 scheme / host / port。两者都拿不到时**不注入**（宁可不追踪，也不在
 * 正文里留一个打不开的外链）。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Slf4j
public class MailTrackingService {

    /** 像素端点前缀（不带 /api，避免被 /api/** 的挑战与鉴权链拦下） */
    public static final String PIXEL_PREFIX = "/mail-open/";

    /** 像素端点后缀 */
    public static final String PIXEL_SUFFIX = ".gif";

    /** 1×1 透明 GIF（标准 43 字节） */
    private static final byte[] PIXEL_GIF = Base64.getDecoder()
            .decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7");

    /** 追踪标识随机源 */
    private final SecureRandom random = new SecureRandom();

    /** 配置 */
    private final MailTrackingProperties properties;

    /** 存储 */
    private final MailTrackingStore store;

    /**
     * 构造服务。
     *
     * @param properties 配置
     */
    public MailTrackingService(MailTrackingProperties properties) {
        this.properties = properties;
        this.store = new FileMailTrackingStore(storeDir(properties), properties.getMaxRecords());
    }

    /**
     * 是否启用。
     *
     * @return 启用返回 {@code true}
     */
    public boolean enabled() {
        return properties.isEnabled();
    }

    /**
     * 准备一次追踪：生成记录并返回注入像素后的正文。
     *
     * <p>不满足条件（未启用 / 非 HTML / 无可用外部地址）时返回 {@code null}，
     * 调用方按原正文发送。</p>
     *
     * @param account 发信账号
     * @param request 发信内容
     * @return 追踪结果；不可追踪返回 {@code null}
     */
    public Prepared prepare(MailboxAccountView account, MailboxSendRequest request) {
        if (!properties.isEnabled() || account == null || request == null) {
            return null;
        }
        String content = request.getContent();
        if (content == null || content.isBlank() || !"html".equalsIgnoreCase(request.getContentType())) {
            return null;
        }
        String baseUrl = baseUrl();
        if (baseUrl == null) {
            return null;
        }
        MailTrackingRecord record = new MailTrackingRecord(
                nextId(),
                String.valueOf(account.getAccountId()),
                String.valueOf(account.getName() == null ? account.getUsername() : account.getName()),
                request.getTo(),
                request.getSubject(),
                System.currentTimeMillis(),
                0,
                null,
                null,
                null,
                null);
        try {
            store.save(record);
        } catch (RuntimeException e) {
            // 存不下就不追踪：不能因为回执落盘失败把发信打断
            log.warn("[mail-tracking] 写入追踪记录失败，本次不注入像素: {}", e.getMessage());
            return null;
        }
        String pixelUrl = baseUrl + PIXEL_PREFIX + record.id() + PIXEL_SUFFIX;
        return new Prepared(record, inject(content, pixelUrl), pixelUrl);
    }

    /**
     * 记录一次像素访问。
     *
     * @param id 追踪标识
     * @param ip 来源 IP
     * @param ua 来源 UA
     * @return 是否命中真实记录（未知标识返回 {@code false}，调用方照常返回像素）
     */
    public boolean recordOpen(String id, String ip, String userAgent) {
        if (id == null || id.isBlank()) {
            return false;
        }
        MailTrackingRecord record = store.find(id);
        if (record == null) {
            return false;
        }
        try {
            store.save(record.opened(System.currentTimeMillis(), truncate(ip, 64), truncate(userAgent, 256)));
            return true;
        } catch (RuntimeException e) {
            log.warn("[mail-tracking] 记录打开失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 列出追踪记录。
     *
     * @param accountId 账号标识（可空）
     * @param limit     条数上限
     * @return 记录清单（按发送时间倒序）
     */
    public List<MailTrackingRecord> list(String accountId, Integer limit) {
        return store.list(accountId, limit == null ? 20 : limit);
    }

    /**
     * 像素字节（固定 1×1 透明 GIF）。
     *
     * @return GIF 字节
     */
    public static byte[] pixel() {
        return PIXEL_GIF.clone();
    }

    /**
     * 取当前请求来源 IP（取 X-Forwarded-For 首段，回落 remoteAddr）。
     *
     * @param request 当前请求（可空）
     * @return IP
     */
    public static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * 把像素追加到正文尾部（有 {@code </body>} 就插在它前面，否则直接追加）。
     *
     * @param html     正文
     * @param pixelUrl 像素地址
     * @return 注入后的正文
     */
    private String inject(String html, String pixelUrl) {
        String pixel = "<img src=\"" + pixelUrl + "\" width=\"1\" height=\"1\" alt=\"\""
                + " style=\"display:block;border:0;outline:none;text-decoration:none\" />";
        String lower = html.toLowerCase(Locale.ROOT);
        int body = lower.lastIndexOf("</body>");
        if (body >= 0) {
            return html.substring(0, body) + pixel + html.substring(body);
        }
        return html + pixel;
    }

    /**
     * 解析像素地址基址（配置优先，其次当前请求；都没有返回 {@code null}）。
     *
     * @return 基址（不带结尾斜杠）
     */
    private String baseUrl() {
        String configured = properties.getBaseUrl();
        if (configured != null && !configured.isBlank()) {
            return trimSlash(configured.trim());
        }
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attributes == null ? null : attributes.getRequest();
        if (request == null) {
            return null;
        }
        String scheme = request.getScheme();
        String host = request.getServerName();
        if (scheme == null || host == null || host.isBlank()) {
            return null;
        }
        int port = request.getServerPort();
        boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        String context = request.getContextPath() == null ? "" : request.getContextPath();
        return scheme + "://" + host + (defaultPort ? "" : ":" + port) + trimSlash(context);
    }

    /**
     * 生成不可枚举的追踪标识（96 位随机，URL 安全）。
     *
     * @return 标识
     */
    private String nextId() {
        byte[] bytes = new byte[12];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 落盘目录（配置优先，缺省工作目录 {@code data/email-tracking}）。
     *
     * @param properties 配置
     * @return 目录
     */
    private static Path storeDir(MailTrackingProperties properties) {
        String configured = properties.getStoreDir();
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured.trim());
        }
        return Path.of("data", "email-tracking");
    }

    /**
     * 去掉结尾斜杠。
     *
     * @param value 地址
     * @return 结果
     */
    private static String trimSlash(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 截断过长文本。
     *
     * @param value 原值
     * @param max   上限
     * @return 截断结果
     */
    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /**
     * 一次追踪准备的结果。
     *
     * @param record   追踪记录
     * @param content  注入像素后的正文
     * @param pixelUrl 完整像素地址（界面可用于手工核对）
     */
    public record Prepared(MailTrackingRecord record, String content, String pixelUrl) {
    }
}
