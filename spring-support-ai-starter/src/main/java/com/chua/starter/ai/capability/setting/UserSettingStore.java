package com.chua.starter.ai.capability.setting;

import java.util.Optional;

/**
 * 用户级设置覆盖端口（{@code sys_ai_user_setting}）。
 *
 * <p>能力模块只按 {@code userId + group + field} 读取用户覆盖值，不读写表结构。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface UserSettingStore {

    /**
     * 读取某用户在某字段上的覆盖值。
     *
     * @param userId 用户标识
     * @param group  分组
     * @param field  字段名
     * @return 用户覆盖值；未覆盖时为空
     */
    Optional<String> getUserValue(String userId, String group, String field);
}
