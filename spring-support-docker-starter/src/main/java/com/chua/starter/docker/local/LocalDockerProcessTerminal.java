package com.chua.starter.docker.local;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LocalDockerProcessTerminal implements DockerTerminal {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(LocalDockerProcessTerminal.class);
   private final Process process;
   private final OutputStream stdin;
   private final Consumer<String> onOutput;
   private final Runnable onClose;
   private final AtomicBoolean closed = new AtomicBoolean(false);
   private final AtomicBoolean closeNotified = new AtomicBoolean(false);

   public LocalDockerProcessTerminal(Process process, Consumer<String> onOutput, Runnable onClose) {
      this.process = process;
      this.stdin = process.getOutputStream();
      this.onOutput = onOutput;
      this.onClose = onClose;
      this.startReader(process.getInputStream());
      this.startReader(process.getErrorStream());
      this.startWatcher();
   }

   private void startReader(InputStream input) {
      Thread thread = new Thread(() -> {
         try (InputStream in = input) {
            byte[] buffer = new byte[4096];

            int read;
            while ((read = in.read(buffer)) >= 0) {
               if (read > 0 && this.onOutput != null) {
                  this.onOutput.accept(new String(buffer, 0, read, StandardCharsets.UTF_8));
               }
            }
         } catch (IOException var7) {
            if (!this.closed.get()) {
               log.debug("[docker-local] 终端输出读取结束: {}", var7.getMessage());
            }
         }
      });
      thread.setDaemon(true);
      thread.setName("docker-local-terminal-" + thread.getId());
      thread.start();
   }

   private void startWatcher() {
      Thread thread = new Thread(() -> {
         try {
            this.process.waitFor();
         } catch (InterruptedException var2) {
            Thread.currentThread().interrupt();
         }

         this.notifyClosed();
      });
      thread.setDaemon(true);
      thread.setName("docker-local-terminal-watch-" + thread.getId());
      thread.start();
   }

   private void notifyClosed() {
      if (this.closeNotified.compareAndSet(false, true) && this.onClose != null) {
         try {
            this.onClose.run();
         } catch (Exception var2) {
            log.debug("[docker-local] 终端关闭回调异常: {}", var2.getMessage());
         }
      }
   }

   @Override
   public void send(String command) throws IOException {
      this.sendRaw(command == null ? "" : command + "\n");
   }

   @Override
   public void sendRaw(String input) throws IOException {
      if (this.closed.get()) {
         throw new IOException("终端已关闭");
      } else {
         synchronized (this.stdin) {
            this.stdin.write(this.normalizeLineEndings(input).getBytes(StandardCharsets.UTF_8));
            this.stdin.flush();
         }
      }
   }

   private String normalizeLineEndings(String input) {
      String text = input == null ? "" : input;
      return text.indexOf(13) < 0 ? text : text.replace("\r\n", "\n").replace('\r', '\n');
   }

   @Override
   public void close() {
      if (this.closed.compareAndSet(false, true)) {
         try {
            this.stdin.close();
         } catch (IOException var3) {
         }

         this.process.destroy();

         try {
            if (!this.process.waitFor(2L, TimeUnit.SECONDS)) {
               this.process.destroyForcibly();
            }
         } catch (InterruptedException var2) {
            Thread.currentThread().interrupt();
            this.process.destroyForcibly();
         }

         this.notifyClosed();
      }
   }
}
