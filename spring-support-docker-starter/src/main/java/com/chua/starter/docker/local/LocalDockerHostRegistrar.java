/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.beans.factory.ObjectProvider
 *  org.springframework.boot.context.event.ApplicationReadyEvent
 *  org.springframework.context.event.EventListener
 *  org.springframework.stereotype.Component
 */
package com.chua.starter.docker.local;

import com.chua.starter.docker.local.LocalDockerExecutor;
import com.chua.starter.docker.support.DockerExecResult;
import com.chua.starter.docker.support.DockerHostLedger;
import java.util.Locale;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class LocalDockerHostRegistrar {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(LocalDockerHostRegistrar.class);
    private static final String LOCAL_ADDRESS = "127.0.0.1";
    private final ObjectProvider<DockerHostLedger> ledgerProvider;
    private final LocalDockerExecutor localExecutor;

    @EventListener(value={ApplicationReadyEvent.class})
    public void onApplicationReady(ApplicationReadyEvent event) {
        Thread thread = new Thread(this::registerSafely, "docker-local-host-registrar");
        thread.setDaemon(true);
        thread.start();
    }

    private void registerSafely() {
        try {
            this.register();
        }
        catch (Exception e) {
            log.warn("[docker] \u672c\u673a Docker \u81ea\u6ce8\u518c\u5931\u8d25\uff08\u4e0d\u5f71\u54cd\u542f\u52a8\uff09: {}", (Object)e.getMessage());
        }
    }

    private void register() throws Exception {
        DockerExecResult probe;
        DockerHostLedger ledger = (DockerHostLedger)this.ledgerProvider.getIfAvailable();
        if (ledger == null) {
            log.debug("[docker] \u5bbf\u4e3b\u672a\u88c5\u914d\u4e3b\u673a\u53f0\u8d26\uff0c\u8df3\u8fc7\u672c\u673a Docker \u81ea\u6ce8\u518c");
            return;
        }
        try {
            probe = this.localExecutor.exec("docker version --format '{{.Server.Version}}'", 15, null);
        }
        catch (Exception e) {
            log.info("[docker] \u672c\u673a\u672a\u68c0\u6d4b\u5230\u53ef\u7528 Docker\uff08{}\uff09\uff0c\u8df3\u8fc7\u81ea\u6ce8\u518c", (Object)e.getMessage());
            return;
        }
        if (!probe.isOk() || probe.out().isBlank()) {
            log.info("[docker] \u672c\u673a\u672a\u68c0\u6d4b\u5230\u53ef\u7528 Docker\uff08\u9000\u51fa\u7801 {}\uff09\uff0c\u8df3\u8fc7\u81ea\u6ce8\u518c", (Object)probe.exitCode());
            return;
        }
        if (ledger.existsByAddress(LOCAL_ADDRESS)) {
            log.info("[docker] \u672c\u673a {} \u5df2\u5b58\u5728\u4e3b\u673a\u8bb0\u5f55\uff0c\u8df3\u8fc7 Docker \u81ea\u6ce8\u518c", (Object)LOCAL_ADDRESS);
            return;
        }
        Long hostId = ledger.registerHost("\u672c\u673a", LOCAL_ADDRESS, 22, this.localOsType(), "CMD");
        if (hostId != null) {
            log.info("[docker] \u5df2\u81ea\u52a8\u6ce8\u518c\u672c\u673a Docker \u4e3b\u673a id={} address={} dockerMode=CMD", (Object)hostId, (Object)LOCAL_ADDRESS);
        } else {
            log.warn("[docker] \u672c\u673a Docker \u81ea\u6ce8\u518c\u672a\u6210\u529f");
        }
    }

    private String localOsType() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "WINDOWS";
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return "MACOS";
        }
        return "LINUX";
    }

    @Generated
    public LocalDockerHostRegistrar(ObjectProvider<DockerHostLedger> ledgerProvider, LocalDockerExecutor localExecutor) {
        this.ledgerProvider = ledgerProvider;
        this.localExecutor = localExecutor;
    }
}

