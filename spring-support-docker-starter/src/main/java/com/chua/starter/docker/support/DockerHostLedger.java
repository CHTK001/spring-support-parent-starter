package com.chua.starter.docker.support;

public interface DockerHostLedger {
   boolean existsByAddress(String address);

   Long registerHost(String name, String address, int port, String osType, String dockerMode);
}
