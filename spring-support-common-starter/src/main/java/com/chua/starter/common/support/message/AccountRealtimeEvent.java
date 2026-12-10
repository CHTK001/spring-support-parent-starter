package com.chua.starter.common.support.message;

/**
 * 账号实时事件（进程内 Spring 事件，跨模块解耦）。
 *
 * <p>消息模块（邮件 / 短信轮询器）发现新消息后发布本事件；账号模块的
 * {@code AccountRealtimeEventListener} 消费后交由账号页统一 SSE 服务广播，
 * 前端按 {@code subscribe("account", event, cb)} 分发，事件名与载荷保持稳定。</p>
 *
 * <p><b>归属</b>：放在 common 层供多模块共享——发布方（message）与消费方（account）
 * 都不该为事件类互相依赖。</p>
 *
 * @param event 事件名（如 new-mail / new-sms）
 * @param data  载荷
 * @author CH
 * @since 4.0.0.63
 */
public record AccountRealtimeEvent(String event, Object data) {

    /**
     * 构造一个实时事件。
     *
     * @param event 事件名
     * @param data  载荷
     * @return 事件实例
     */
    public static AccountRealtimeEvent of(String event, Object data) {
        return new AccountRealtimeEvent(event, data);
    }
}
