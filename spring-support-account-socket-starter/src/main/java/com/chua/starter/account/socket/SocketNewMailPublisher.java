package com.chua.starter.account.socket;

import com.chua.socket.support.session.SocketSessionTemplate;
import com.chua.starter.account.mail.MailboxMessage;
import com.chua.starter.account.mail.notify.NewMailNotifier;
import com.chua.starter.common.support.text.json.Json;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 新邮件 Socket 推送实现。
 *
 * <p>账号模块轮询到新邮件后经 {@link NewMailNotifier} 契约调用本类，把事件广播给
 * 前端：前端 {@code subscribe("account", "new-mail")} 即可收到推送，配合浏览器
 * Notification 与未读徽标使用。</p>
 *
 * <p>本类属于可安装扩展（独立 starter，可经 OSGi 后装）：账号模块本身不依赖
 * Socket，未安装本扩展时轮询与 SSE 推送照常工作。即便已安装，只要宿主没开
 * {@code plugin.socket.enable}（容器里没有 {@link SocketSessionTemplate}），
 * 经 {@link ObjectProvider} 取不到实现即静默跳过。不向宿主塞任何 Controller、
 * 定时任务或表迁移（R5）。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Slf4j
@RequiredArgsConstructor
public class SocketNewMailPublisher implements NewMailNotifier {

    private final ObjectProvider<SocketSessionTemplate> templateProvider;

    /**
     * 发布新邮件通知。
     *
     * <p>统一广播到所有在线客户端，由前端按 accountId 自行过滤；推送失败
     * 不影响轮询本身。</p>
     *
     * <p><b>消息契约</b>：必须用 {@code "message"} 事件广播，载荷为
     * {@code {module, event, data, timestamp}}——前端 {@code subscribe("account", "new-mail")}
     * 按 {@code module + event} 分发，字段平铺或换事件名都会收不到。</p>
     *
     * @param accountId   产生新邮件的账号标识
     * @param accountName 账号名称（展示用）
     * @param count       新邮件条数
     * @param latest      最新一封（含主题、发件人、发送时间）
     */
    @Override
    public void publish(String accountId, String accountName, int count, MailboxMessage latest) {
        SocketSessionTemplate template = templateProvider.getIfAvailable();
        if (template == null) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>(6);
        data.put("accountId", accountId);
        data.put("accountName", accountName);
        data.put("count", count);
        data.put("latest", latest);
        Map<String, Object> payload = new LinkedHashMap<>(6);
        payload.put("module", "account");
        payload.put("event", "new-mail");
        payload.put("data", data);
        payload.put("timestamp", System.currentTimeMillis());
        String json = Json.toJson(payload);
        try {
            template.broadcast("message", json);
            log.debug("[mail-notify] 推送新邮件: accountId={}, count={}", accountId, count);
        } catch (Exception e) {
            // 推送失败不影响轮询本身
            log.warn("[mail-notify] 推送新邮件失败: accountId={}, error={}", accountId, e.getMessage());
        }
    }
}
