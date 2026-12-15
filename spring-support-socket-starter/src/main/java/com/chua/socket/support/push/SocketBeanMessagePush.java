package com.chua.socket.support.push;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.common.support.spi.annotations.SpiDescribe;
import com.chua.common.support.spi.annotations.SpiParam;
import com.chua.common.support.task.message.MessagePush;
import com.chua.common.support.task.message.MessageRequest;
import com.chua.common.support.task.message.MessageResponse;
import com.chua.common.support.task.message.TemplateInfo;
import com.chua.common.support.utils.StringUtils;
import com.chua.socket.support.session.SocketSessionTemplate;
import com.chua.spring.support.configuration.SpringBeanUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Socket 推送的消息渠道适配（SPI 名称 {@code socket-bean}，渠道名 {@code socket}）。
 *
 * <p>把业务层的消息通知请求（{@link MessagePush}）落到本模块的在线会话上：
 * 复用宿主容器里的 {@link SocketSessionTemplate} Bean 做定向投递，不自建任何连接。
 * 与 {@code redis-bean} 分发器同模式——实现由 SPI 创建（无参构造）、发送时才从宿主
 * 上下文借模板，因此未开启 Socket 的宿主直接返回失败、不影响其它渠道。</p>
 *
 * <p>与站内消息渠道的区别：站内消息是业务渠道（固定事件 {@code message/push}，
 * 承载信封）；本渠道是传输级实时推送——调用方用 {@code subject} 指定事件名
 * （缺省 {@code push}），{@code content} 即原始载荷，{@code extra.module}
 * 指定事件所属模块（缺省 {@code message}），可向前端推送任意自定义事件。</p>
 *
 * <h3>载荷协议</h3>
 * <pre>
 *   event: {{subject}}（缺省 push）
 *   payload: { module, event, subject, content, target, sendTime, data? }
 * </pre>
 *
 * <p>通知业务（渠道、模板、台账）归消息业务模块；本适配只做「契约请求 → 会话投递」，
 * 不持有渠道配置、不读写任何业务表。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@Spi({"socket-bean", "socket"})
@SpiDescribe(
        value = "Socket 实时推送",
        type = "SOCKET",
        desc = "把消息作为自定义事件实时推送到目标用户在线会话（subject=事件名，缺省 push）",
        optional = {
                @SpiParam(value = "socket.module", desc = "事件所属模块，缺省 message", type = "String")
        }
)
public class SocketBeanMessagePush implements MessagePush {

    /**
     * SPI 注册名。
     */
    public static final String PROVIDER = "socket-bean";

    /**
     * 渠道名（业务侧渠道列表与提供商渠道字段使用）。
     */
    public static final String CHANNEL = "socket";

    /**
     * 缺省事件名。
     */
    private static final String DEFAULT_EVENT = "push";

    /**
     * 缺省事件模块。
     */
    private static final String DEFAULT_MODULE = "message";

    /**
     * 时间格式。
     */
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 渠道标识。恒为 {@code socket-bean}（SPI 注册名）；业务渠道名 {@code socket}
     * 作为别名同时可达，见 {@link #CHANNEL}。
     *
     * @return {@code socket-bean}
     */
    @Override
    public String getProvider() {
        return PROVIDER;
    }

    /**
     * 推送到目标用户的在线会话。
     *
     * @param request 消息请求：{@code to}=用户 ID，{@code subject}=事件名，{@code content}=载荷
     * @return 推送结果；宿主未装配会话模板时返回失败而不抛异常
     */
    @Override
    public MessageResponse send(MessageRequest request) {
        String userId = request.getTo();
        if (StringUtils.isBlank(userId)) {
            return MessageResponse.failure("Socket 推送接收人（用户ID）不能为空");
        }
        SocketSessionTemplate template = socketTemplate();
        if (template == null) {
            log.warn("[socket-bean] 渠道未就绪（宿主未装配 SocketSessionTemplate）: userId={}", userId);
            return MessageResponse.failure("Socket 推送未启用：宿主未装配 SocketSessionTemplate");
        }
        long start = System.currentTimeMillis();
        String event = StringUtils.isBlank(request.getSubject()) ? DEFAULT_EVENT : request.getSubject().trim();
        Map<String, Object> extra = request.getExtra();
        String module = extra == null || extra.get("module") == null
                ? DEFAULT_MODULE : String.valueOf(extra.get("module")).trim();
        try {
            Map<String, Object> payload = new LinkedHashMap<>(8);
            payload.put("module", StringUtils.isBlank(module) ? DEFAULT_MODULE : module);
            payload.put("event", event);
            payload.put("subject", request.getSubject());
            payload.put("content", request.getContent());
            payload.put("target", userId);
            payload.put("sendTime", LocalDateTime.now().format(TIME_FORMATTER));
            if (extra != null && extra.get("data") != null) {
                payload.put("data", extra.get("data"));
            }
            template.sendToUser(userId, event, Json.toJson(payload));
            return MessageResponse.builder()
                    .success(true)
                    .durationMillis(System.currentTimeMillis() - start)
                    .build();
        } catch (Exception e) {
            log.error("[socket-bean] 推送失败: userId={}, event={}", userId, event, e);
            return MessageResponse.failure(e.getMessage());
        }
    }

    /**
     * 模板类能力不适用于实时推送。
     *
     * @return 空列表
     */
    @Override
    public List<TemplateInfo> listTemplates() {
        return Collections.emptyList();
    }

    /**
     * 模板类能力不适用于实时推送。
     *
     * @param templateId 模板标识
     * @return 恒为 {@code null}
     */
    @Override
    public TemplateInfo getTemplate(String templateId) {
        return null;
    }

    /**
     * 从宿主上下文取 Socket 会话模板（与 redis-bean 同口径，不持有宿主 Bean）。
     *
     * @return 会话模板；未装配返回 {@code null}
     */
    private SocketSessionTemplate socketTemplate() {
        ApplicationContext context = SpringBeanUtils.getApplicationContext();
        if (context == null) {
            return null;
        }
        return context.getBeanProvider(SocketSessionTemplate.class).getIfAvailable();
    }
}
