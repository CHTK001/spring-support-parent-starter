package com.chua.starter.docker.local;

import com.chua.ssh.support.client.SshClient.TerminalOperation;
import java.io.IOException;

public class SshDockerTerminal implements DockerTerminal {
   private final TerminalOperation terminal;

   public SshDockerTerminal(TerminalOperation terminal) {
      this.terminal = terminal;
   }

   @Override
   public void send(String command) throws IOException {
      this.terminal.send(command);
   }

   @Override
   public void sendRaw(String input) throws IOException {
      this.terminal.sendRaw(input);
   }

   @Override
   public void close() {
      this.terminal.close();
   }
}
