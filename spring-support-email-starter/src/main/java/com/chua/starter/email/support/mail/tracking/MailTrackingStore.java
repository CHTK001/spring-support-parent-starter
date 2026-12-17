package com.chua.starter.email.support.mail.tracking;

import java.util.List;

/**
 * 阅读回执存储。
 *
 * <p>追踪数据由本模块自己持有，不写邮件服务器、也不进账号表；宿主需要持久化时提供自己的
 * 实现（如落库），缺省实现是工作目录下的文本文件。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public interface MailTrackingStore {

    /**
     * 写入（或覆盖）一条记录。
     *
     * @param record 记录
     */
    void save(MailTrackingRecord record);

    /**
     * 按标识取记录。
     *
     * @param id 追踪标识
     * @return 记录；不存在返回 {@code null}
     */
    MailTrackingRecord find(String id);

    /**
     * 列出某账号的追踪记录（按发送时间倒序）。
     *
     * @param accountId 账号标识（可空表示不限账号）
     * @param limit     最多返回条数
     * @return 记录清单
     */
    List<MailTrackingRecord> list(String accountId, int limit);
}
