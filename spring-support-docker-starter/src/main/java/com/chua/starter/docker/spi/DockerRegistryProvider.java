/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.spi;

import com.chua.starter.docker.spi.RegistryConfig;
import java.util.List;
import java.util.Map;

public interface DockerRegistryProvider {
    public String type();

    public String displayName();

    public List<Map<String, Object>> search(RegistryConfig var1, String var2, int var3);

    public List<String> tags(RegistryConfig var1, String var2);

    public String pullRef(RegistryConfig var1, String var2);

    public boolean test(RegistryConfig var1);
}

