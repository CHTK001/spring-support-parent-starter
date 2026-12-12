/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  io.swagger.v3.oas.annotations.media.Schema
 *  lombok.Generated
 */
package com.chua.starter.docker.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Generated;

@Schema(description="Docker \u5bb9\u5668\u6a21\u677f")
public class DockerTemplate {
    @Schema(description="\u6a21\u677f\u6807\u8bc6\uff0c\u65b0\u589e\u65f6\u4e3a\u7a7a")
    private String id;
    @Schema(description="\u6a21\u677f\u540d\u79f0")
    private String name;
    @Schema(description="\u8bf4\u660e\uff0c\u53ef\u7a7a")
    private String description;
    @Schema(description="\u955c\u50cf\u540d\uff08\u542b tag\uff09", example="nginx:alpine")
    private String image;
    @Schema(description="\u955c\u50cf\u5e93\u6807\u8bc6\uff0c\u53ef\u7a7a")
    private String registryId;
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
    @Schema(description="\u521b\u5efa\u65f6\u95f4")
    private String createdAt;
    @Schema(description="\u66f4\u65b0\u65f6\u95f4")
    private String updatedAt;

    @Generated
    public DockerTemplate() {
    }

    @Generated
    public String getId() {
        return this.id;
    }

    @Generated
    public String getName() {
        return this.name;
    }

    @Generated
    public String getDescription() {
        return this.description;
    }

    @Generated
    public String getImage() {
        return this.image;
    }

    @Generated
    public String getRegistryId() {
        return this.registryId;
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
    public String getCreatedAt() {
        return this.createdAt;
    }

    @Generated
    public String getUpdatedAt() {
        return this.updatedAt;
    }

    @Generated
    public void setId(String id) {
        this.id = id;
    }

    @Generated
    public void setName(String name) {
        this.name = name;
    }

    @Generated
    public void setDescription(String description) {
        this.description = description;
    }

    @Generated
    public void setImage(String image) {
        this.image = image;
    }

    @Generated
    public void setRegistryId(String registryId) {
        this.registryId = registryId;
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
    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    @Generated
    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Generated
    public boolean equals(Object o) {
        if (o == this) {
            return true;
        }
        if (!(o instanceof DockerTemplate)) {
            return false;
        }
        DockerTemplate other = (DockerTemplate)o;
        if (!other.canEqual(this)) {
            return false;
        }
        Boolean this$pull = this.getPull();
        Boolean other$pull = other.getPull();
        if (this$pull == null ? other$pull != null : !((Object)this$pull).equals(other$pull)) {
            return false;
        }
        String this$id = this.getId();
        String other$id = other.getId();
        if (this$id == null ? other$id != null : !this$id.equals(other$id)) {
            return false;
        }
        String this$name = this.getName();
        String other$name = other.getName();
        if (this$name == null ? other$name != null : !this$name.equals(other$name)) {
            return false;
        }
        String this$description = this.getDescription();
        String other$description = other.getDescription();
        if (this$description == null ? other$description != null : !this$description.equals(other$description)) {
            return false;
        }
        String this$image = this.getImage();
        String other$image = other.getImage();
        if (this$image == null ? other$image != null : !this$image.equals(other$image)) {
            return false;
        }
        String this$registryId = this.getRegistryId();
        String other$registryId = other.getRegistryId();
        if (this$registryId == null ? other$registryId != null : !this$registryId.equals(other$registryId)) {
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
        String this$createdAt = this.getCreatedAt();
        String other$createdAt = other.getCreatedAt();
        if (this$createdAt == null ? other$createdAt != null : !this$createdAt.equals(other$createdAt)) {
            return false;
        }
        String this$updatedAt = this.getUpdatedAt();
        String other$updatedAt = other.getUpdatedAt();
        return !(this$updatedAt == null ? other$updatedAt != null : !this$updatedAt.equals(other$updatedAt));
    }

    @Generated
    protected boolean canEqual(Object other) {
        return other instanceof DockerTemplate;
    }

    @Generated
    public int hashCode() {
        int PRIME = 59;
        int result = 1;
        Boolean $pull = this.getPull();
        result = result * 59 + ($pull == null ? 43 : ((Object)$pull).hashCode());
        String $id = this.getId();
        result = result * 59 + ($id == null ? 43 : $id.hashCode());
        String $name = this.getName();
        result = result * 59 + ($name == null ? 43 : $name.hashCode());
        String $description = this.getDescription();
        result = result * 59 + ($description == null ? 43 : $description.hashCode());
        String $image = this.getImage();
        result = result * 59 + ($image == null ? 43 : $image.hashCode());
        String $registryId = this.getRegistryId();
        result = result * 59 + ($registryId == null ? 43 : $registryId.hashCode());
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
        String $createdAt = this.getCreatedAt();
        result = result * 59 + ($createdAt == null ? 43 : $createdAt.hashCode());
        String $updatedAt = this.getUpdatedAt();
        result = result * 59 + ($updatedAt == null ? 43 : $updatedAt.hashCode());
        return result;
    }

    @Generated
    public String toString() {
        return "DockerTemplate(id=" + this.getId() + ", name=" + this.getName() + ", description=" + this.getDescription() + ", image=" + this.getImage() + ", registryId=" + this.getRegistryId() + ", command=" + this.getCommand() + ", ports=" + String.valueOf(this.getPorts()) + ", env=" + String.valueOf(this.getEnv()) + ", volumes=" + String.valueOf(this.getVolumes()) + ", network=" + this.getNetwork() + ", restartPolicy=" + this.getRestartPolicy() + ", pull=" + this.getPull() + ", createdAt=" + this.getCreatedAt() + ", updatedAt=" + this.getUpdatedAt() + ")";
    }
}

