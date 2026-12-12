package com.chua.starter.docker.local;

import java.io.IOException;

public interface DockerTerminal extends AutoCloseable {
   void send(String command) throws IOException;

   void sendRaw(String input) throws IOException;

   @Override
   void close();
}
