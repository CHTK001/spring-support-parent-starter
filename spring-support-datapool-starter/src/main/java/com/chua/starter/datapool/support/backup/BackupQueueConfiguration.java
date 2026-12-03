package com.chua.starter.datapool.support.backup;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 备份队列调度开关。
 *
 * <p>队列 worker 依赖 {@code @Scheduled}；宿主未开启定时任务时，这里补上，
 * 保证引入 datapool 即具备「落表 + 定时执行」的完整能力。</p>
 *
 * @author CH
 * @since 2026/12/02
 */
@Configuration
@EnableScheduling
public class BackupQueueConfiguration {
}
