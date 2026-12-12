package com.chua.starter.docker;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Generated;

@Schema(
   description = "Docker 容器创建请求"
)
public class DockerCreateRequest {
   @Schema(
      description = "容器名称，可空"
   )
   private String name;
   @Schema(
      description = "镜像名（含 tag）",
      example = "nginx:alpine"
   )
   private String image;
   @Schema(
      description = "覆盖镜像 CMD 的启动命令，可空"
   )
   private String command;
   @Schema(
      description = "端口映射（host:container[/proto]）"
   )
   private List<String> ports;
   @Schema(
      description = "环境变量（KEY=VALUE）"
   )
   private List<String> env;
   @Schema(
      description = "卷映射（宿主路径:容器路径）"
   )
   private List<String> volumes;
   @Schema(
      description = "加入的网络名，可空"
   )
   private String network;
   @Schema(
      description = "重启策略",
      example = "unless-stopped"
   )
   private String restartPolicy;
   @Schema(
      description = "创建前是否拉取镜像"
   )
   private Boolean pull;
   @Schema(
      description = "镜像库标识，可空"
   )
   private String registryId;
   @Schema(
      description = "模板标识，可空"
   )
   private String templateId;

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
   public void setName(final String name) {
      this.name = name;
   }

   @Generated
   public void setImage(final String image) {
      this.image = image;
   }

   @Generated
   public void setCommand(final String command) {
      this.command = command;
   }

   @Generated
   public void setPorts(final List<String> ports) {
      this.ports = ports;
   }

   @Generated
   public void setEnv(final List<String> env) {
      this.env = env;
   }

   @Generated
   public void setVolumes(final List<String> volumes) {
      this.volumes = volumes;
   }

   @Generated
   public void setNetwork(final String network) {
      this.network = network;
   }

   @Generated
   public void setRestartPolicy(final String restartPolicy) {
      this.restartPolicy = restartPolicy;
   }

   @Generated
   public void setPull(final Boolean pull) {
      this.pull = pull;
   }

   @Generated
   public void setRegistryId(final String registryId) {
      this.registryId = registryId;
   }

   @Generated
   public void setTemplateId(final String templateId) {
      this.templateId = templateId;
   }

   @Generated
   @Override
   public boolean equals(final Object o) {
      if (o == this) {
         return true;
      } else if (!(o instanceof DockerCreateRequest other)) {
         return false;
      } else if (!other.canEqual(this)) {
         return false;
      } else {
         Object this$pull = this.getPull();
         Object other$pull = other.getPull();
         if (this$pull == null ? other$pull == null : this$pull.equals(other$pull)) {
            Object this$name = this.getName();
            Object other$name = other.getName();
            if (this$name == null ? other$name == null : this$name.equals(other$name)) {
               Object this$image = this.getImage();
               Object other$image = other.getImage();
               if (this$image == null ? other$image == null : this$image.equals(other$image)) {
                  Object this$command = this.getCommand();
                  Object other$command = other.getCommand();
                  if (this$command == null ? other$command == null : this$command.equals(other$command)) {
                     Object this$ports = this.getPorts();
                     Object other$ports = other.getPorts();
                     if (this$ports == null ? other$ports == null : this$ports.equals(other$ports)) {
                        Object this$env = this.getEnv();
                        Object other$env = other.getEnv();
                        if (this$env == null ? other$env == null : this$env.equals(other$env)) {
                           Object this$volumes = this.getVolumes();
                           Object other$volumes = other.getVolumes();
                           if (this$volumes == null ? other$volumes == null : this$volumes.equals(other$volumes)) {
                              Object this$network = this.getNetwork();
                              Object other$network = other.getNetwork();
                              if (this$network == null ? other$network == null : this$network.equals(other$network)) {
                                 Object this$restartPolicy = this.getRestartPolicy();
                                 Object other$restartPolicy = other.getRestartPolicy();
                                 if (this$restartPolicy == null ? other$restartPolicy == null : this$restartPolicy.equals(other$restartPolicy)) {
                                    Object this$registryId = this.getRegistryId();
                                    Object other$registryId = other.getRegistryId();
                                    if (this$registryId == null ? other$registryId == null : this$registryId.equals(other$registryId)) {
                                       Object this$templateId = this.getTemplateId();
                                       Object other$templateId = other.getTemplateId();
                                       return this$templateId == null ? other$templateId == null : this$templateId.equals(other$templateId);
                                    } else {
                                       return false;
                                    }
                                 } else {
                                    return false;
                                 }
                              } else {
                                 return false;
                              }
                           } else {
                              return false;
                           }
                        } else {
                           return false;
                        }
                     } else {
                        return false;
                     }
                  } else {
                     return false;
                  }
               } else {
                  return false;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      }
   }

   @Generated
   protected boolean canEqual(final Object other) {
      return other instanceof DockerCreateRequest;
   }

   @Generated
   @Override
   public int hashCode() {
      int PRIME = 59;
      int result = 1;
      Object $pull = this.getPull();
      result = result * 59 + ($pull == null ? 43 : $pull.hashCode());
      Object $name = this.getName();
      result = result * 59 + ($name == null ? 43 : $name.hashCode());
      Object $image = this.getImage();
      result = result * 59 + ($image == null ? 43 : $image.hashCode());
      Object $command = this.getCommand();
      result = result * 59 + ($command == null ? 43 : $command.hashCode());
      Object $ports = this.getPorts();
      result = result * 59 + ($ports == null ? 43 : $ports.hashCode());
      Object $env = this.getEnv();
      result = result * 59 + ($env == null ? 43 : $env.hashCode());
      Object $volumes = this.getVolumes();
      result = result * 59 + ($volumes == null ? 43 : $volumes.hashCode());
      Object $network = this.getNetwork();
      result = result * 59 + ($network == null ? 43 : $network.hashCode());
      Object $restartPolicy = this.getRestartPolicy();
      result = result * 59 + ($restartPolicy == null ? 43 : $restartPolicy.hashCode());
      Object $registryId = this.getRegistryId();
      result = result * 59 + ($registryId == null ? 43 : $registryId.hashCode());
      Object $templateId = this.getTemplateId();
      return result * 59 + ($templateId == null ? 43 : $templateId.hashCode());
   }

   @Generated
   @Override
   public String toString() {
      return "DockerCreateRequest(name="
         + this.getName()
         + ", image="
         + this.getImage()
         + ", command="
         + this.getCommand()
         + ", ports="
         + this.getPorts()
         + ", env="
         + this.getEnv()
         + ", volumes="
         + this.getVolumes()
         + ", network="
         + this.getNetwork()
         + ", restartPolicy="
         + this.getRestartPolicy()
         + ", pull="
         + this.getPull()
         + ", registryId="
         + this.getRegistryId()
         + ", templateId="
         + this.getTemplateId()
         + ")";
   }
}
