package com.chua.starter.common.support.user;

import java.util.List;

/**
 * 用户查询契约。
 *
 * <p>公共业务模块（消息、支付发券等）需要按用户名搜索用户、按 ID 批量取用户、
 * 按角色编码取联系方式时，只依赖本契约；真实实现由部署宿主（system 等）装配，
 * 未装配时 {@code ObjectProvider<UserQuery>} 取不到即降级（不报错）。契约归
 * {@code spring-support-common-starter}，不得放进业务 starter 逼上层反向依赖。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface UserQuery {

    /**
     * 按关键词搜索用户（下拉项）。
     *
     * @param keyword 关键词（用户名/昵称）
     * @param limit   最大返回数
     * @return 用户选项列表
     */
    List<UserOption> search(String keyword, int limit);

    /**
     * 按用户 ID 批量取用户选项。
     *
     * @param userIds 用户 ID 列表
     * @return 用户选项列表
     */
    List<UserOption> findByUserIds(List<Long> userIds);

    /**
     * 按角色编码取联系方式（默认空实现，实现类可覆盖）。
     *
     * @param roleKeys 角色编码列表
     * @return 联系方式列表；不支持时返回空列表
     */
    default List<UserContact> findContactsByRoleKeys(List<String> roleKeys) {
        return List.of();
    }
}
