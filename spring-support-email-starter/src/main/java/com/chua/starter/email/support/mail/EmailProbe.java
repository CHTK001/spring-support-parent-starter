package com.chua.starter.email.support.mail;

import com.chua.common.support.utils.StringUtils;
import jakarta.mail.Folder;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.Transport;
import lombok.extern.slf4j.Slf4j;

import java.util.Properties;

/**
 * 邮箱服务器连通性探测
 *
 * <p>邮箱配置只有真正握手一次才算生效，否则管理员面对的是"填了但没人用"的假配置。
 * 本类分别用 SMTP(SMTPS) 与 IMAP(IMAPS) 完成连接+认证，并把失败原因原样带回，
 * 供配置页直接展示。</p>
 *
 * <p><b>配置来源</b>：主机、端口、加密方式与明文授权码全部来自
 * {@link MailProbeTarget}（由账号模块按「账号管理的 EMAIL 账号」解析），
 * 本类不再读 {@code sys_setting} 的 smtp 分组，也不自行推导主机 / 端口。</p>
 *
 * @since 4.0.0.50
 * @author CH
 */
@Slf4j
public final class EmailProbe {

    /**
     * 连接超时(毫秒)
     */
    private static final String CONNECT_TIMEOUT = "5000";

    /**
     * 读取超时(毫秒)
     */
    private static final String READ_TIMEOUT = "8000";

    /**
     * 未配置账号时的统一说明
     */
    private static final String NO_ACCOUNT = "未配置邮件账号（请在账号管理里添加 EMAIL 账号并设为默认）";

    /**
     * 探测结果
     *
     * @param success 是否握手并认证成功
     * @param message 成功为服务端标识，失败为异常原因
     * @param cost    耗时(毫秒)
     */
    public record ProbeResult(boolean success, String message, long cost) {
    }

    /**
     * 私有构造器，禁止实例化（纯静态工具类）。
     */
    private EmailProbe() {
    }

    /**
     * 探测发信通道：连接 SMTP 并提交认证
     *
     * @param target 邮箱探测目标
     * @return 探测结果，目标为空（未配置账号）时直接返回未配置
     */
    public static ProbeResult probeSmtp(MailProbeTarget target) {
        if (null == target || StringUtils.isBlank(target.getHost())) {
            return new ProbeResult(false, NO_ACCOUNT + "，SMTP 主机未填写", 0);
        }
        long start = System.currentTimeMillis();
        Properties props = new Properties();
        props.setProperty("mail.smtp.host", target.getHost());
        props.setProperty("mail.smtp.port", String.valueOf(target.getPort()));
        props.setProperty("mail.smtp.auth", "true");
        props.setProperty("mail.smtp.connectiontimeout", CONNECT_TIMEOUT);
        props.setProperty("mail.smtp.timeout", READ_TIMEOUT);
        if (target.isSsl()) {
            props.setProperty("mail.smtp.ssl.enable", "true");
        } else if (target.isStarttls()) {
            props.setProperty("mail.smtp.starttls.enable", "true");
        }
        String address = target.getHost() + ":" + target.getPort();
        try {
            Transport transport = Session.getInstance(props).getTransport(target.isSsl() ? "smtps" : "smtp");
            transport.connect(target.getHost(), target.getPort(), target.getUsername(), target.getPassword());
            transport.close();
            return new ProbeResult(true, "SMTP " + address + " 认证通过", System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("SMTP 探测失败: {}, 原因: {}", address, e.getMessage());
            return new ProbeResult(false, "SMTP " + address + " 失败: " + e.getMessage(),
                    System.currentTimeMillis() - start);
        }
    }

    /**
     * 探测收信通道：连接 IMAP、打开收件箱并读取邮件总数
     *
     * @param target 邮箱探测目标
     * @return 探测结果，目标为空（未配置账号）时直接返回未配置
     */
    public static ProbeResult probeImap(MailProbeTarget target) {
        if (null == target || StringUtils.isBlank(target.getImapHost())) {
            return new ProbeResult(false, NO_ACCOUNT + "，IMAP 主机未填写", 0);
        }
        // 与账号模块的收信实现同一口径：ssl 为真走 IMAPS，否则走 IMAP
        String protocol = target.isSsl() ? "imaps" : "imap";
        String host = target.getImapHost();
        int port = target.getImapPort();
        String prefix = "mail." + protocol + ".";
        long start = System.currentTimeMillis();
        Properties props = new Properties();
        props.setProperty(prefix + "host", host);
        props.setProperty(prefix + "port", String.valueOf(port));
        props.setProperty(prefix + "connectiontimeout", CONNECT_TIMEOUT);
        props.setProperty(prefix + "timeout", READ_TIMEOUT);
        if (target.isSsl()) {
            props.setProperty(prefix + "ssl.enable", "true");
        }
        Store store = null;
        Folder inbox = null;
        String address = host + ":" + port;
        try {
            Session session = Session.getInstance(props);
            store = session.getStore(protocol);
            store.connect(host, port, target.getUsername(), target.getPassword());
            inbox = store.getFolder("INBOX");
            inbox.open(Folder.READ_ONLY);
            int total = inbox.getMessageCount();
            return new ProbeResult(true, "IMAP " + address + " 认证通过，收件箱邮件数 " + total,
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("IMAP 探测失败: {}, 原因: {}", address, e.getMessage());
            return new ProbeResult(false, "IMAP " + address + " 失败: " + e.getMessage(),
                    System.currentTimeMillis() - start);
        } finally {
            close(inbox);
            close(store);
        }
    }

    /**
     * 关闭收件箱（忽略异常）。
     *
     * @param folder 收件箱
     */
    private static void close(Folder folder) {
        if (null == folder) {
            return;
        }
        try {
            folder.close(false);
        } catch (Exception e) {
            log.debug("[email] 关闭收件箱失败，已忽略: {}", e.getMessage());
        }
    }

    /**
     * 关闭存储（忽略异常）。
     *
     * @param store 存储
     */
    private static void close(Store store) {
        if (null == store) {
            return;
        }
        try {
            store.close();
        } catch (Exception e) {
            log.debug("[email] 关闭存储失败，已忽略: {}", e.getMessage());
        }
    }
}
