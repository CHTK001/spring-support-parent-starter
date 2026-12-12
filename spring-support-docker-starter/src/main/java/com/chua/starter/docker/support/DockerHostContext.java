/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.network.net.NetUtils
 */
package com.chua.starter.docker.support;

import com.chua.common.support.network.net.NetUtils;

public record DockerHostContext(Long hostId, String name, String address, Integer port, String osType, String dockerMode, String dockerApiUrl, String username, String password, String privateKey, String userId, long expiresAt, String nonce) {
    public static final String OS_WINDOWS = "WINDOWS";

    public DockerHostContext {
        if (hostId == null) {
            throw new IllegalArgumentException("\u4e3b\u673a\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
        }
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("\u4e3b\u673a\u5730\u5740\u4e0d\u80fd\u4e3a\u7a7a");
        }
    }

    public static DockerHostContext ofHost(Long hostId, String name, String address, Integer port, String osType, String dockerMode, String dockerApiUrl) {
        return new DockerHostContext(hostId, name, address, port, osType, dockerMode, dockerApiUrl, null, null, null, null, Long.MAX_VALUE, "");
    }

    public boolean isApiMode() {
        return "API".equalsIgnoreCase(this.dockerMode);
    }

    public boolean isWindows() {
        return OS_WINDOWS.equalsIgnoreCase(this.osType);
    }

    public boolean isLocal() {
        return DockerHostContext.isLocalAddress(this.address);
    }

    public boolean hasKey() {
        return this.privateKey != null && !this.privateKey.isBlank();
    }

    public static boolean isLocalAddress(String address) {
        return NetUtils.isLocalAddress((String)address);
    }

    public String describe() {
        return "hostId=" + this.hostId + " address=" + this.address + " port=" + this.port + " os=" + this.osType + " mode=" + this.dockerMode;
    }
}

