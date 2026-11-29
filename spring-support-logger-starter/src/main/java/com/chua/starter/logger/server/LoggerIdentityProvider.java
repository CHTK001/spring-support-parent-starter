package com.chua.starter.logger.server;

import java.util.Set;
import java.util.stream.Collectors;

/** 宿主认证体系提供的当前身份；不从请求头、任意属性或 traceId 推断权限。 */
@FunctionalInterface
public interface LoggerIdentityProvider {
    /** 未登录时返回 null；实现须在每次调用时解析当前请求身份。 */
    Identity currentIdentity();

    /** 已认证用户、管理员状态及宿主授予权限的不可变快照。 */
    record Identity(String userId, boolean admin, Set<String> permissions) {
        /** 空权限视为未获应用授权，不从客户端提供的应用名推断权限。 */
        public Identity {
            permissions = permissions == null ? Set.of() : permissions.stream()
                    .filter(permission -> permission != null && !permission.isBlank())
                    .collect(Collectors.toUnmodifiableSet());
        }

        /** 兼容仅提供身份的宿主；非管理员须通过三参构造器提供应用权限。 */
        public Identity(String userId, boolean admin) {
            this(userId, admin, Set.of());
        }

        /** 允许管理员、指定应用写权限或显式授予全部应用写权限的身份上报。 */
        public boolean canWriteApp(String app) {
            return admin || permissions.contains("logger:app:*:write")
                    || permissions.contains("logger:app:" + app + ":write");
        }
    }
}
