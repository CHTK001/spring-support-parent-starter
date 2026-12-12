/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.model;

import java.io.Serializable;
import java.util.List;

public class DockerNetworkRequest
implements Serializable {
    private static final long serialVersionUID = 1L;
    private String name;
    private String driver;
    private List<String> options;

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDriver() {
        return this.driver;
    }

    public void setDriver(String driver) {
        this.driver = driver;
    }

    public List<String> getOptions() {
        return this.options;
    }

    public void setOptions(List<String> options) {
        this.options = options;
    }
}

