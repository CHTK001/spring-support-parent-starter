package com.chua.starter.docker.spi;

import lombok.Generated;

public class RegistryConfig {
   private String id;
   private String name;
   private String type;
   private String url;
   private String username;
   private String password;
   private String namespace;
   private Boolean enabled;
   private Boolean builtin;
   private String createdAt;
   private String updatedAt;

   public boolean enabledOrDefault() {
      return !Boolean.FALSE.equals(this.enabled);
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
   public String getType() {
      return this.type;
   }

   @Generated
   public String getUrl() {
      return this.url;
   }

   @Generated
   public String getUsername() {
      return this.username;
   }

   @Generated
   public String getPassword() {
      return this.password;
   }

   @Generated
   public String getNamespace() {
      return this.namespace;
   }

   @Generated
   public Boolean getEnabled() {
      return this.enabled;
   }

   @Generated
   public Boolean getBuiltin() {
      return this.builtin;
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
   public void setId(final String id) {
      this.id = id;
   }

   @Generated
   public void setName(final String name) {
      this.name = name;
   }

   @Generated
   public void setType(final String type) {
      this.type = type;
   }

   @Generated
   public void setUrl(final String url) {
      this.url = url;
   }

   @Generated
   public void setUsername(final String username) {
      this.username = username;
   }

   @Generated
   public void setPassword(final String password) {
      this.password = password;
   }

   @Generated
   public void setNamespace(final String namespace) {
      this.namespace = namespace;
   }

   @Generated
   public void setEnabled(final Boolean enabled) {
      this.enabled = enabled;
   }

   @Generated
   public void setBuiltin(final Boolean builtin) {
      this.builtin = builtin;
   }

   @Generated
   public void setCreatedAt(final String createdAt) {
      this.createdAt = createdAt;
   }

   @Generated
   public void setUpdatedAt(final String updatedAt) {
      this.updatedAt = updatedAt;
   }

   @Generated
   @Override
   public boolean equals(final Object o) {
      if (o == this) {
         return true;
      } else if (!(o instanceof RegistryConfig other)) {
         return false;
      } else if (!other.canEqual(this)) {
         return false;
      } else {
         Object this$enabled = this.getEnabled();
         Object other$enabled = other.getEnabled();
         if (this$enabled == null ? other$enabled == null : this$enabled.equals(other$enabled)) {
            Object this$builtin = this.getBuiltin();
            Object other$builtin = other.getBuiltin();
            if (this$builtin == null ? other$builtin == null : this$builtin.equals(other$builtin)) {
               Object this$id = this.getId();
               Object other$id = other.getId();
               if (this$id == null ? other$id == null : this$id.equals(other$id)) {
                  Object this$name = this.getName();
                  Object other$name = other.getName();
                  if (this$name == null ? other$name == null : this$name.equals(other$name)) {
                     Object this$type = this.getType();
                     Object other$type = other.getType();
                     if (this$type == null ? other$type == null : this$type.equals(other$type)) {
                        Object this$url = this.getUrl();
                        Object other$url = other.getUrl();
                        if (this$url == null ? other$url == null : this$url.equals(other$url)) {
                           Object this$username = this.getUsername();
                           Object other$username = other.getUsername();
                           if (this$username == null ? other$username == null : this$username.equals(other$username)) {
                              Object this$password = this.getPassword();
                              Object other$password = other.getPassword();
                              if (this$password == null ? other$password == null : this$password.equals(other$password)) {
                                 Object this$namespace = this.getNamespace();
                                 Object other$namespace = other.getNamespace();
                                 if (this$namespace == null ? other$namespace == null : this$namespace.equals(other$namespace)) {
                                    Object this$createdAt = this.getCreatedAt();
                                    Object other$createdAt = other.getCreatedAt();
                                    if (this$createdAt == null ? other$createdAt == null : this$createdAt.equals(other$createdAt)) {
                                       Object this$updatedAt = this.getUpdatedAt();
                                       Object other$updatedAt = other.getUpdatedAt();
                                       return this$updatedAt == null ? other$updatedAt == null : this$updatedAt.equals(other$updatedAt);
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
      return other instanceof RegistryConfig;
   }

   @Generated
   @Override
   public int hashCode() {
      int PRIME = 59;
      int result = 1;
      Object $enabled = this.getEnabled();
      result = result * 59 + ($enabled == null ? 43 : $enabled.hashCode());
      Object $builtin = this.getBuiltin();
      result = result * 59 + ($builtin == null ? 43 : $builtin.hashCode());
      Object $id = this.getId();
      result = result * 59 + ($id == null ? 43 : $id.hashCode());
      Object $name = this.getName();
      result = result * 59 + ($name == null ? 43 : $name.hashCode());
      Object $type = this.getType();
      result = result * 59 + ($type == null ? 43 : $type.hashCode());
      Object $url = this.getUrl();
      result = result * 59 + ($url == null ? 43 : $url.hashCode());
      Object $username = this.getUsername();
      result = result * 59 + ($username == null ? 43 : $username.hashCode());
      Object $password = this.getPassword();
      result = result * 59 + ($password == null ? 43 : $password.hashCode());
      Object $namespace = this.getNamespace();
      result = result * 59 + ($namespace == null ? 43 : $namespace.hashCode());
      Object $createdAt = this.getCreatedAt();
      result = result * 59 + ($createdAt == null ? 43 : $createdAt.hashCode());
      Object $updatedAt = this.getUpdatedAt();
      return result * 59 + ($updatedAt == null ? 43 : $updatedAt.hashCode());
   }

   @Generated
   @Override
   public String toString() {
      return "RegistryConfig(id="
         + this.getId()
         + ", name="
         + this.getName()
         + ", type="
         + this.getType()
         + ", url="
         + this.getUrl()
         + ", username="
         + this.getUsername()
         + ", password="
         + this.getPassword()
         + ", namespace="
         + this.getNamespace()
         + ", enabled="
         + this.getEnabled()
         + ", builtin="
         + this.getBuiltin()
         + ", createdAt="
         + this.getCreatedAt()
         + ", updatedAt="
         + this.getUpdatedAt()
         + ")";
   }
}
