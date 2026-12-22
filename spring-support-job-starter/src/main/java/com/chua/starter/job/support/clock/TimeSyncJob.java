package com.chua.starter.job.support.clock;

import com.chua.common.support.utils.TimeUtils;
import com.chua.starter.job.support.JobProperties;
import com.chua.starter.job.support.annotation.Job;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.io.IOException;

/**
 * 时钟同步任务：把本机系统时间对齐到配置的 NTP 时间源。
 *
 * <h3>为什么不做集中广播</h3>
 * <p>多台服务器各自对同一个时间源校时，时钟误差就被收敛到同一基准；由中心下发「现在几点」
 * 反而会额外引入一次网络往返与消息时序误差。因此集群里每台服务器都执行同一个任务，
 * 指向同一个 {@code plugin.job.time-sync.address} 即可。</p>
 *
 * <h3>失败口径</h3>
 * <p>改系统时间需要管理员 / root 权限。权限不足、时间源不可达、NTP 应答异常都<b>原样抛出</b>，
 * 不吞掉、不降级成 WARN：让调度台账把这一轮记成 FAILED，运维才能从执行记录里看到时钟没对齐。</p>
 *
 * <h3>两种触发</h3>
 * <ul>
 *   <li>{@code @Job}：进基座台账，可在调度页看到执行记录、失败重试与告警；</li>
 *   <li>{@code @Scheduled}：本机独立触发，未启用 job 调度链路时也能校时。</li>
 * </ul>
 * <p>两者共用 {@code plugin.job.time-sync.cron}，启用开关为
 * {@code plugin.job.time-sync.enabled}（默认关闭）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RequiredArgsConstructor
public class TimeSyncJob {

    /**
     * 处理器名（与 {@code sys_job_execute_bean} 一致）
     */
    public static final String NAME = "timeSyncJob";

    /**
     * 调度配置
     */
    private final JobProperties properties;

    /**
     * 校时入口：失败抛异常，让台账记 FAILED。
     *
     * @throws IOException 校时命令执行失败或权限不足时抛出系统真实错误
     */
    @Job(value = NAME, desc = "把本机系统时间对齐到配置的 NTP 时间源（各节点各自指向同一时间源）")
    public void sync() throws IOException {
        String address = properties.getTimeSync().getAddress();
        long offsetMs;
        if (address == null || address.isBlank()) {
            offsetMs = TimeUtils.syncTime();
        } else {
            offsetMs = TimeUtils.syncTime(address.trim());
        }
        log.info("[job] 时钟已对齐 address={} 偏移={}ms", address == null ? "(default)" : address, offsetMs);
    }

    /**
     * 本机定时入口（cron 取 {@code plugin.job.time-sync.cron}）。
     *
     * @throws IOException 校时失败时抛出
     */
    @Scheduled(cron = "${plugin.job.time-sync.cron:0 0/30 * * * ?}")
    public void scheduled() throws IOException {
        sync();
    }
}
