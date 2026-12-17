package com.chua.starter.lowcode.store;

import com.chua.starter.lowcode.entity.LowcodePage;
import com.chua.starter.lowcode.entity.LowcodePageVersion;

import java.util.List;
import java.util.Optional;

/**
 * 低代码页面仓储契约。
 *
 * <p>业务只依赖这一层：生产实现是 {@link LowcodePageStore}（JDBC），
 * 测试可用内存实现替换，从而在不连库的情况下验证全部业务规则。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface LowcodePageRepository {

    /**
     * 分页查询。
     *
     * @param keyword 名称/编码关键字，空串不过滤
     * @param type    类型，空串不过滤
     * @param status  状态，空串不过滤
     * @param offset  偏移量
     * @param limit   条数
     * @return 页面列表
     */
    List<LowcodePage> list(String keyword, String type, String status, int offset, int limit);

    /**
     * 统计。
     *
     * @param keyword 名称/编码关键字
     * @param type    类型
     * @param status  状态
     * @return 总数
     */
    long count(String keyword, String type, String status);

    /**
     * 按主键读取。
     *
     * @param id 主键
     * @return 页面
     */
    Optional<LowcodePage> get(String id);

    /**
     * 按编码读取。
     *
     * @param code 编码
     * @return 页面
     */
    Optional<LowcodePage> getByCode(String code);

    /**
     * 保存（存在即更新）。
     *
     * @param page 页面
     */
    void save(LowcodePage page);

    /**
     * 删除。
     *
     * @param id 主键
     * @return 是否删除成功
     */
    boolean delete(String id);

    /**
     * 写入发布快照（同页面同版本重复发布时覆盖）。
     *
     * @param version 快照
     */
    void saveVersion(LowcodePageVersion version);

    /**
     * 列出页面的发布快照，按版本号倒序。
     *
     * @param pageId 页面主键
     * @param limit  条数上限
     * @return 快照列表
     */
    List<LowcodePageVersion> listVersions(String pageId, int limit);

    /**
     * 读取指定版本快照。
     *
     * @param pageId    页面主键
     * @param versionNo 版本号
     * @return 快照
     */
    Optional<LowcodePageVersion> getVersion(String pageId, int versionNo);

    /**
     * 按保留策略裁剪快照。
     *
     * <p>删除「超出最近 {@code keep} 条」或「早于 {@code beforeMillis}」的快照，
     * 但永远保留 {@code protectedVersionNo}（当前发布版本）。</p>
     *
     * @param pageId             页面主键
     * @param keep               保留条数，0 不按条数裁剪
     * @param beforeMillis       超龄截止时间，0 不按时间裁剪
     * @param protectedVersionNo 必须保留的版本号，0 表示无保护版本
     * @return 实际删除条数
     */
    int pruneVersions(String pageId, int keep, long beforeMillis, int protectedVersionNo);
}
