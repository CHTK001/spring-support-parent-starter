package com.chua.starter.docker.local;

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

   @EventListener({ApplicationReadyEvent.class})
   public void onApplicationReady(ApplicationReadyEvent event) {
      Thread thread = new Thread(this::registerSafely, "docker-local-host-registrar");
      thread.setDaemon(true);
      thread.start();
   }

   private void registerSafely() {
      try {
         this.register();
      } catch (Exception var2) {
         log.warn("[docker] 本机 Docker 自注册失败（不影响启动）: {}", var2.getMessage());
      }
   }

   private void register() throws Exception {
      DockerHostLedger ledger = (DockerHostLedger)this.ledgerProvider.getIfAvailable();
      if (ledger == null) {
         log.debug("[docker] 宿主未装配主机台账，跳过本机 Docker 自注册");
      } else {
         DockerExecResult probe;
         try {
            probe = this.localExecutor.exec("docker version --format '{{.Server.Version}}'", 15, null);
         } catch (Exception var4) {
            log.info("[docker] 本机未检测到可用 Docker（{}），跳过自注册", var4.getMessage());
            return;
         }

         if (!probe.isOk() || probe.out().isBlank()) {
            log.info("[docker] 本机未检测到可用 Docker（退出码 {}），跳过自注册", probe.exitCode());
         } else if (ledger.existsByAddress("127.0.0.1")) {
            log.info("[docker] 本机 {} 已存在主机记录，跳过 Docker 自注册", "127.0.0.1");
         } else {
            Long hostId = ledger.registerHost("本机", "127.0.0.1", 22, this.localOsType(), "CMD");
            if (hostId != null) {
               log.info("[docker] 已自动注册本机 Docker 主机 id={} address={} dockerMode=CMD", hostId, "127.0.0.1");
            } else {
               log.warn("[docker] 本机 Docker 自注册未成功");
            }
         }
      }
   }

   private String localOsType() {
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      if (os.contains("win")) {
         return "WINDOWS";
      } else {
         return !os.contains("mac") && !os.contains("darwin") ? "LINUX" : "MACOS";
      }
   }

   @Generated
   public LocalDockerHostRegistrar(final ObjectProvider<DockerHostLedger> ledgerProvider, final LocalDockerExecutor localExecutor) {
      this.ledgerProvider = ledgerProvider;
      this.localExecutor = localExecutor;
   }
}
