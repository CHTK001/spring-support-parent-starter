/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  io.swagger.v3.oas.annotations.media.Schema
 *  lombok.Generated
 */
package com.chua.starter.docker;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Generated;

@Schema(description="Docker \u5bb9\u5668\u521b\u5efa\u8bf7\u6c42")
public class DockerCreateRequest {
    @Schema(description="\u5bb9\u5668\u540d\u79f0\uff0c\u53ef\u7a7a")
    private String name;
    @Schema(description="\u955c\u50cf\u540d\uff08\u542b tag\uff09", example="nginx:alpine")
    private String image;
    @Schema(description="\u8986\u76d6\u955c\u50cf CMD \u7684\u542f\u52a8\u547d\u4ee4\uff0c\u53ef\u7a7a")
    private String command;
    @Schema(description="\u7aef\u53e3\u6620\u5c04\uff08host:container[/proto]\uff09")
    private List<String> ports;
    @Schema(description="\u73af\u5883\u53d8\u91cf\uff08KEY=VALUE\uff09")
    private List<String> env;
    @Schema(description="\u5377\u6620\u5c04\uff08\u5bbf\u4e3b\u8def\u5f84:\u5bb9\u5668\u8def\u5f84\uff09")
    private List<String> volumes;
    @Schema(description="\u52a0\u5165\u7684\u7f51\u7edc\u540d\uff0c\u53ef\u7a7a")
    private String network;
    @Schema(description="\u91cd\u542f\u7b56\u7565", example="unless-stopped")
    private String restartPolicy;
    @Schema(description="\u521b\u5efa\u524d\u662f\u5426\u62c9\u53d6\u955c\u50cf")
    private Boolean pull;
    @Schema(description="\u955c\u50cf\u5e93\u6807\u8bc6\uff0c\u53ef\u7a7a")
    private String registryId;
    @Schema(description="\u6a21\u677f\u6807\u8bc6\uff0c\u53ef\u7a7a")
    private String templateId;

    @Generated
    public DockerCreateRequest() {
    }

    @Generated
    public String getName() {
        return this.name;
    }

    @Generated
    public String getImage() {
        return this.image;
    }

    @Generated
    public String getCommand() {
        return this.command;
    }

    @Generated
    public List<String> getPorts() {
        return this.ports;
    }

    @Generated
    public List<String> getEnv() {
        return this.env;
    }

    @Generated
    public List<String> getVolumes() {
        return this.volumes;
    }

    @Generated
    public String getNetwork() {
        return this.network;
    }

    @Generated
    public String getRestartPolicy() {
        return this.restartPolicy;
    }

    @Generated
    public Boolean getPull() {
        return this.pull;
    }

    @Generated
    public String getRegistryId() {
        return this.registryId;
    }

    @Generated
    public String getTemplateId() {
        return this.templateId;
    }

    @Generated
    public void setName(String name) {
        this.name = name;
    }

    @Generated
    public void setImage(String image) {
        this.image = image;
    }

    @Generated
    public void setCommand(String command) {
        this.command = command;
    }

    @Generated
    public void setPorts(List<String> ports) {
        this.ports = ports;
    }

    @Generated
    public void setEnv(List<String> env) {
        this.env = env;
    }

    @Generated
    public void setVolumes(List<String> volumes) {
        this.volumes = volumes;
    }

    @Generated
    public void setNetwork(String network) {
        this.network = network;
    }

    @Generated
    public void setRestartPolicy(String restartPolicy) {
        this.restartPolicy = restartPolicy;
    }

    @Generated
    public void setPull(Boolean pull) {
        this.pull = pull;
    }

    @Generated
    public void setRegistryId(String registryId) {
        this.registryId = registryId;
    }

    @Generated
    public void setTemplateId(String templateId) {
        this.templateId = templateId;
    }

    @Generated
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof DockerCreateRequest)) {
            return false;
        }
        DockerCreateRequest other = (DockerCreateRequest)o;
        if (!other.canEqual(this)) {
            return false;
        }
        Boolean this$pull = this.getPull();
        Boolean other$pull = other.getPull();
        if (this$pull == null ? other$pull != null : !((Object)this$pull).equals(other$pull)) {
            return false;
        }
        String this$name = this.getName();
        String other$name = other.getName();
        if (this$name == null ? other$name != null : !this$name.equals(other$name)) {
            return false;
        }
        String this$image = this.getImage();
        String other$image = other.getImage();
        if (this$image == null ? other$image != null : !this$image.equals(other$image)) {
            return false;
        }
        String this$command = this.getCommand();
        String other$command = other.getCommand();
        if (this$command == null ? other$command != null : !this$command.equals(other$command)) {
            return false;
        }
        List<String> this$ports = this.getPorts();
        List<String> other$ports = other.getPorts();
        if (this$ports == null ? other$ports != null : !((Object)this$ports).equals(other$ports)) {
            return false;
        }
        List<String> this$env = this.getEnv();
        List<String> other$env = other.getEnv();
        if (this$env == null ? other$env != null : !((Object)this$env).equals(other$env)) {
            return false;
        }
        List<String> this$volumes = this.getVolumes();
        List<String> other$volumes = other.getVolumes();
        if (this$volumes == null ? other$volumes != null : !((Object)this$volumes).equals(other$volumes)) {
            return false;
        }
        String this$network = this.getNetwork();
        String other$network = other.getNetwork();
        if (this$network == null ? other$network != null : !this$network.equals(other$network)) {
            return false;
        }
        String this$restartPolicy = this.getRestartPolicy();
        String other$restartPolicy = other.getRestartPolicy();
        if (this$restartPolicy == null ? other$restartPolicy != null : !this$restartPolicy.equals(other$restartPolicy)) {
            return false;
        }
        String this$registryId = this.getRegistryId();
        String other$registryId = other.getRegistryId();
        if (this$registryId == null ? other$registryId != null : !this$registryId.equals(other$registryId)) {
            return false;
        }
        String this$templateId = this.getTemplateId();
        String other$templateId = other.getTemplateId();
        return !(this$templateId == null ? other$templateId != null : !this$templateId.equals(other$templateId));
    }

    @Generated
    protected boolean canEqual(Object other) {
        return other instanceof DockerCreateRequest;
    }

    @Generated
    public int hashCode() {
        int PRIME = 59;
        int result = 1;
        Boolean $pull = this.getPull();
        result = result * 59 + ($pull == null ? 43 : ((Object)$pull).hashCode());
        String $name = this.getName();
        result = result * 59 + ($name == null ? 43 : $name.hashCode());
        String $image = this.getImage();
        result = result * 59 + ($image == null ? 43 : $image.hashCode());
        String $command = this.getCommand();
        result = result * 59 + ($command == null ? 43 : $command.hashCode());
        List<String> $ports = this.getPorts();
        result = result * 59 + ($ports == null ? 43 : ((Object)$ports).hashCode());
        List<String> $env = this.getEnv();
        result = result * 59 + ($env == null ? 43 : ((Object)$env).hashCode());
        List<String> $volumes = this.getVolumes();
        result = result * 59 + ($volumes == null ? 43 : ((Object)$volumes).hashCode());
        String $network = this.getNetwork();
        result = result * 59 + ($network == null ? 43 : $network.hashCode());
        String $restartPolicy = this.getRestartPolicy();
        result = result * 59 + ($restartPolicy == null ? 43 : $restartPolicy.hashCode());
        String $registryId = this.getRegistryId();
        result = result * 59 + ($registryId == null ? 43 : $registryId.hashCode());
        String $templateId = this.getTemplateId();
        result = result * 59 + ($templateId == null ? 43 : $templateId.hashCode());
        return result;
    }

    @Generated
    public String toString() {
        return "DockerCreateRequest(name=" + this.getName() + ", image=" + this.getImage() + ", command=" + this.getCommand() + ", ports=" + String.valueOf(this.getPorts()) + ", env=" + String.valueOf(this.getEnv()) + ", volumes=" + String.valueOf(this.getVolumes()) + ", network=" + this.getNetwork() + ", restartPolicy=" + this.getRestartPolicy() + ", pull=" + this.getPull() + ", registryId=" + this.getRegistryId() + ", templateId=" + this.getTemplateId() + ")";
    }
}

