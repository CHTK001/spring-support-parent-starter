package com.chua.starter.docker.support;

import com.chua.common.support.network.net.NetUtils;

public record DockerHostContext(
   Long hostId,
   String name,
   String address,
   Integer port,
   String osType,
   String dockerMode,
   String dockerApiUrl,
   String username,
   String password,
   String privateKey,
   String userId,
   long expiresAt,
   String nonce
) {
   public static final String OS_WINDOWS = "WINDOWS";

   public DockerHostContext(
      Long hostId,
      String name,
      String address,
      Integer port,
      String osType,
      String dockerMode,
      String dockerApiUrl,
      String username,
      String password,
      String privateKey,
      String userId,
      long expiresAt,
      String nonce
   ) {
      if (hostId == null) {
         throw new IllegalArgumentException("主机标识不能为空");
      } else if (address != null && !address.isBlank()) {
         this.hostId = hostId;
         this.name = name;
         this.address = address;
         this.port = port;
         this.osType = osType;
         this.dockerMode = dockerMode;
         this.dockerApiUrl = dockerApiUrl;
         this.username = username;
         this.password = password;
         this.privateKey = privateKey;
         this.userId = userId;
         this.expiresAt = expiresAt;
         this.nonce = nonce;
      } else {
         throw new IllegalArgumentException("主机地址不能为空");
      }
   }

   public static DockerHostContext ofHost(Long hostId, String name, String address, Integer port, String osType, String dockerMode, String dockerApiUrl) {
      return new DockerHostContext(hostId, name, address, port, osType, dockerMode, dockerApiUrl, null, null, null, null, Long.MAX_VALUE, "");
   }

   public boolean isApiMode() {
      return "API".equalsIgnoreCase(this.dockerMode);
   }

   public boolean isWindows() {
      return "WINDOWS".equalsIgnoreCase(this.osType);
   }

   public boolean isLocal() {
      return isLocalAddress(this.address);
   }

   public boolean hasKey() {
      return this.privateKey != null && !this.privateKey.isBlank();
   }

   public static boolean isLocalAddress(String address) {
      return NetUtils.isLocalAddress(address);
   }

   public String describe() {
      return "hostId=" + this.hostId + " address=" + this.address + " port=" + this.port + " os=" + this.osType + " mode=" + this.dockerMode;
   }
}
