package com.chua.starter.docker.local;

import com.chua.starter.docker.support.DockerExecResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LocalDockerExecutor {
   @Generated
   private static final Logger log = LoggerFactory.getLogger(LocalDockerExecutor.class);
   public static final int DEFAULT_TIMEOUT_SECONDS = 30;

   public DockerExecResult exec(String command, int timeoutSeconds, Consumer<String> onLine) throws Exception {
      LocalDockerExecutor.ParsedCommand parsed = this.parse(command);
      ProcessBuilder builder = new ProcessBuilder(parsed.args());
      if (parsed.mergeStderr()) {
         builder.redirectErrorStream(true);
      }

      Process process;
      try {
         process = builder.start();
      } catch (IOException var14) {
         return new DockerExecResult(127, "", "docker: command not found (" + var14.getMessage() + ")");
      }

      StringBuilder stdout = new StringBuilder();
      StringBuilder stderr = new StringBuilder();
      Thread outReader = this.readLines(process.getInputStream(), line -> {
         if (onLine != null) {
            onLine.accept(line);
         }

         synchronized (stdout) {
            stdout.append(line).append('\n');
         }
      });
      Thread errReader = parsed.mergeStderr() ? null : this.drain(process.getErrorStream(), stderr);

      boolean finished;
      try {
         finished = process.waitFor((long)timeoutSeconds, TimeUnit.SECONDS);
      } catch (InterruptedException var13) {
         Thread.currentThread().interrupt();
         process.destroyForcibly();
         throw new IllegalStateException("本机命令被中断: " + parsed.args().get(0), var13);
      }

      if (!finished) {
         process.destroyForcibly();
         outReader.join(1000L);
         if (errReader != null) {
            errReader.join(1000L);
         }

         throw new IllegalStateException("本机命令执行超时(" + timeoutSeconds + "s): " + String.join(" ", parsed.args()));
      } else {
         outReader.join(TimeUnit.SECONDS.toMillis(5L));
         if (errReader != null) {
            errReader.join(TimeUnit.SECONDS.toMillis(5L));
         }

         return new DockerExecResult(process.exitValue(), stdout.toString(), stderr.toString());
      }
   }

   public LocalDockerExecutor.FollowHandle follow(String command, Consumer<String> onLine) throws Exception {
      LocalDockerExecutor.ParsedCommand parsed = this.parse(command);
      ProcessBuilder builder = new ProcessBuilder(parsed.args());
      if (parsed.mergeStderr()) {
         builder.redirectErrorStream(true);
      }

      Process process = builder.start();
      Thread outReader = this.readLines(process.getInputStream(), onLine);
      if (!parsed.mergeStderr()) {
         this.drain(process.getErrorStream(), new StringBuilder());
      }

      return new LocalDockerExecutor.FollowHandle(process, outReader);
   }

   public DockerTerminal openTerminal(String containerId, String shell, Consumer<String> onOutput, Runnable onClose) throws Exception {
      List<String> args = new ArrayList<>();
      args.add("docker");
      args.add("exec");
      args.add("-i");
      args.add(containerId);

      for (String part : (shell == null ? "" : shell).trim().split("\\s+")) {
         if (!part.isBlank()) {
            args.add(part);
         }
      }

      Process process = new ProcessBuilder(args).start();
      return new LocalDockerProcessTerminal(process, onOutput, onClose);
   }

   public DockerExecResult login(String username, String host, String password, Consumer<String> onLine) throws Exception {
      Process process;
      try {
         process = new ProcessBuilder("docker", "login", "-u", username, "--password-stdin", host).start();
      } catch (IOException var13) {
         return new DockerExecResult(127, "", "docker: command not found (" + var13.getMessage() + ")");
      }

      String safe = password == null ? "" : password.replace("\r", "").replace("\n", "");

      try (OutputStream stdin = process.getOutputStream()) {
         stdin.write((safe + "\n").getBytes(StandardCharsets.UTF_8));
         stdin.flush();
      }

      StringBuilder stdout = new StringBuilder();
      StringBuilder stderr = new StringBuilder();
      Thread outReader = this.readLines(process.getInputStream(), line -> {
         synchronized (stdout) {
            stdout.append(line).append('\n');
         }

         if (onLine != null) {
            onLine.accept(line);
         }
      });
      Thread errReader = this.drain(process.getErrorStream(), stderr);
      boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
      if (!finished) {
         process.destroyForcibly();
         outReader.join(1000L);
         errReader.join(1000L);
         throw new IllegalStateException("本机 docker login 执行超时");
      } else {
         outReader.join(TimeUnit.SECONDS.toMillis(5L));
         errReader.join(TimeUnit.SECONDS.toMillis(5L));
         return new DockerExecResult(process.exitValue(), stdout.toString(), stderr.toString());
      }
   }

   private Thread readLines(InputStream input, Consumer<String> onLine) {
      Thread thread = new Thread(() -> {
         String line;
         try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8), 8192)) {
            while ((line = reader.readLine()) != null) {
               if (onLine != null) {
                  onLine.accept(line);
               }
            }
         } catch (IOException var7) {
            log.debug("[docker-local] 读取进程输出结束: {}", var7.getMessage());
         }
      });
      thread.setDaemon(true);
      thread.setName("docker-local-exec-" + thread.getId());
      thread.start();
      return thread;
   }

   private Thread drain(InputStream input, StringBuilder target) {
      Thread thread = new Thread(() -> {
         try (InputStream in = input) {
            byte[] buffer = new byte[8192];

            int read;
            while ((read = in.read(buffer)) >= 0) {
               synchronized (target) {
                  target.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
               }
            }
         } catch (IOException var10) {
            log.debug("[docker-local] 排空进程输出结束: {}", var10.getMessage());
         }
      });
      thread.setDaemon(true);
      thread.setName("docker-local-drain-" + thread.getId());
      thread.start();
      return thread;
   }

   private LocalDockerExecutor.ParsedCommand parse(String command) {
      String raw = command == null ? "" : command.trim();
      if (raw.isEmpty()) {
         throw new IllegalArgumentException("本机 Docker 命令不能为空");
      } else {
         List<String> args = new ArrayList<>();
         boolean mergeStderr = false;
         int i = 0;
         int n = raw.length();

         while (i < n) {
            char c = raw.charAt(i);
            if (Character.isWhitespace(c)) {
               i++;
            } else {
               if (this.isCommandSeparator(raw, i)) {
                  break;
               }

               StringBuilder token = new StringBuilder();
               boolean inSingle = false;
               boolean inDouble = false;

               while (true) {
                  if (i < n) {
                     char ch = raw.charAt(i);
                     if (inSingle) {
                        if (ch == '\'') {
                           if (i + 3 < n && raw.charAt(i + 1) == '\\' && raw.charAt(i + 2) == '\'' && raw.charAt(i + 3) == '\'') {
                              token.append('\'');
                              i += 4;
                              continue;
                           }

                           inSingle = false;
                           i++;
                           continue;
                        }

                        token.append(ch);
                        i++;
                        continue;
                     }

                     if (inDouble) {
                        if (ch == '"') {
                           inDouble = false;
                           i++;
                           continue;
                        }

                        if (ch == '\\' && i + 1 < n) {
                           char next = raw.charAt(i + 1);
                           if (next == '"' || next == '\\') {
                              token.append(next);
                              i += 2;
                              continue;
                           }
                        }

                        token.append(ch);
                        i++;
                        continue;
                     }

                     if (ch == '\'') {
                        inSingle = true;
                        i++;
                        continue;
                     }

                     if (ch == '"') {
                        inDouble = true;
                        i++;
                        continue;
                     }

                     if (!Character.isWhitespace(ch) && !this.isCommandSeparator(raw, i)) {
                        token.append(ch);
                        i++;
                        continue;
                     }
                  }

                  String value = token.toString();
                  if ("2>&1".equals(value)) {
                     mergeStderr = true;
                  } else if (!value.matches("^\\d*[>&].*") && !value.isEmpty()) {
                     args.add(value);
                  }
                  break;
               }
            }
         }

         if (args.isEmpty()) {
            throw new IllegalArgumentException("本机 Docker 命令解析结果为空: " + raw);
         } else {
            return new LocalDockerExecutor.ParsedCommand(List.copyOf(args), mergeStderr);
         }
      }
   }

   private boolean isCommandSeparator(String raw, int index) {
      char c = raw.charAt(index);
      return c != ';' && c != '|' ? c == '&' && index + 1 < raw.length() && raw.charAt(index + 1) == '&' : true;
   }

   public static final class FollowHandle implements AutoCloseable {
      private final Process process;
      private final Thread reader;

      FollowHandle(Process process, Thread reader) {
         this.process = process;
         this.reader = reader;
      }

      public int await() {
         try {
            this.process.waitFor();
         } catch (InterruptedException var3) {
            Thread.currentThread().interrupt();
         }

         try {
            this.reader.join(TimeUnit.SECONDS.toMillis(5L));
         } catch (InterruptedException var2) {
            Thread.currentThread().interrupt();
         }

         return this.process.exitValue();
      }

      @Override
      public void close() {
         if (this.process.isAlive()) {
            this.process.destroy();

            try {
               if (!this.process.waitFor(2L, TimeUnit.SECONDS)) {
                  this.process.destroyForcibly();
               }
            } catch (InterruptedException var2) {
               Thread.currentThread().interrupt();
               this.process.destroyForcibly();
            }
         }
      }
   }

   private static record ParsedCommand(List<String> args, boolean mergeStderr) {
   }
}
