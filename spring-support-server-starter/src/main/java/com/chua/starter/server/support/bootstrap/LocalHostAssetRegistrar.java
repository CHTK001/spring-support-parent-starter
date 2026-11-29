package com.chua.starter.server.support.bootstrap;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chua.starter.server.support.entity.MonitorServer;
import com.chua.starter.server.support.service.MonitorServerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * 本机资产自动注册（需求 ②.2：主机资产默认含当前主机、默认内置采集）。
 *
 * <p>应用启动后检查 {@code monitor_server} 表：若无本机（按主机名或 IP 匹配）记录，
 * 则插入一条启用状态的本机资产。采集方式为服务端内置 LOCAL 采集（不跑独立 agent 进程），
 * 本模块只负责资产登记，采集能力由监控引擎提供。</p>
 *
 * <p>可通过 {@code plugin.monitor.local-asset.enabled=false} 关闭自动注册。
 * 注册失败只告警不阻断启动（如表尚未初始化，下次启动自动重试）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "plugin.monitor.local-asset", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class LocalHostAssetRegistrar implements ApplicationRunner {

    /**
     * 主机资产服务（本模块自有表，直接使用）
     */
    private final MonitorServerService monitorServerService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            register();
        } catch (Exception e) {
            log.warn("[monitor-asset] 本机资产自动注册失败（不阻断启动）: {}", e.getMessage());
        }
    }

    /**
     * 执行注册：无本机记录时插入一条启用状态的本机资产。
     *
     * @throws Exception 获取本机信息或读写数据库失败
     */
    private void register() throws Exception {
        InetAddress local = InetAddress.getLocalHost();
        String host = local.getHostName();
        String ip = resolveLocalIp(local);
        String os = (System.getProperty("os.name", "") + " " + System.getProperty("os.version", "")).trim();

        Long exists = monitorServerService.count(Wrappers.<MonitorServer>lambdaQuery()
                .eq(MonitorServer::getServerHost, host)
                .or()
                .eq(MonitorServer::getServerIp, ip));
        if (exists != null && exists > 0) {
            log.info("[monitor-asset] 本机资产已存在（host={}, ip={}），跳过自动注册", host, ip);
            return;
        }

        MonitorServer server = new MonitorServer();
        server.setServerName(host);
        server.setServerIp(ip);
        server.setServerHost(host);
        server.setServerOs(os);
        server.setServerStatus(1);
        server.setServerRemark("启动时自动注册的本机资产（内置采集）");
        monitorServerService.save(server);
        log.info("[monitor-asset] 已自动注册本机资产: id={}, host={}, ip={}, os={}",
                server.getServerId(), host, ip, os);
    }

    /**
     * 解析本机非回环 IP：优先取站点内网地址，取不到退回 getLocalHost 的地址。
     *
     * @param local getLocalHost 结果
     * @return 本机 IP
     */
    private String resolveLocalIp(InetAddress local) {
        if (!local.isLoopbackAddress()) {
            return local.getHostAddress();
        }
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                for (InterfaceAddress ia : nic.getInterfaceAddresses()) {
                    InetAddress addr = ia == null ? null : ia.getAddress();
                    if (addr != null && addr.isSiteLocalAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[monitor-asset] 网卡枚举失败，回退 getLocalHost 地址: {}", e.getMessage());
        }
        return local.getHostAddress();
    }
}
