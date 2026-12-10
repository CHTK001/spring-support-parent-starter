package com.chua.starter.email.support.mail;

import java.util.List;
import java.util.Map;

/**
 * 邮件域向上层索要账号与凭据的契约。
 *
 * <p><b>方向</b>：本接口由底层（本模块）声明，由上层（account）实现。这样邮件能力不需要
 * 认识 {@code SysAccount}、账号 Mapper 或密钥库，上层也能按自己的存储与解密策略实现。</p>
 *
 * <p><b>缺失即降级</b>：宿主没有装配实现时，邮件端点应回「邮件能力未启用」而不是抛
 * {@code NullPointerException}；实现方在账号不存在、凭据缺失时返回 {@code null} 即可，由调用方翻译成业务错误。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface MailboxCredentialResolver {

    /**
     * 按账号标识取视图。
     *
     * @param accountId 账号标识
     * @return 账号视图；不存在返回 {@code null}
     */
    MailboxAccountView find(String accountId);

    /**
     * 枚举全部账号（是否过滤停用由实现决定，调用方按 {@link MailboxAccountView#enabled()} 判断）。
     *
     * @return 账号视图列表，不得返回 {@code null}
     */
    List<MailboxAccountView> list();

    /**
     * 按种类取默认账号（部署级优先）。
     *
     * @param kind 账号种类，如 {@code EMAIL}
     * @return 默认账号；没有可用账号返回 {@code null}
     */
    MailboxAccountView resolveDefault(String kind);

    /**
     * 取账号的明文凭据（口令 / 授权码 / 令牌）。
     *
     * <p>调用方只在建立连接前取一次，不缓存、不落日志、不回显。</p>
     *
     * @param accountId 账号标识
     * @return 明文凭据；账号不存在或无凭据返回 {@code null}
     */
    String secret(String accountId);

    /**
     * 登记一个新账号（临时邮箱领取用），并返回落库后的视图。
     *
     * <p><b>账号台账属上层</b>：本模块只描述「需要这样一条账号记录」，创建、归属、判重、
     * 加密落库全部由上层实现；实现方应保持与自家创建接口一致的校验与约束。</p>
     *
     * @param input 账号字段（不含 {@code accountId}，落库后由实现方生成并回填）
     * @return 落库后的账号视图；实现不支持写入（如只读解析器）返回 {@code null}
     */
    default MailboxAccountView create(MailboxAccountDraft input) {
        return null;
    }

    /**
     * 删除一个账号（临时邮箱销毁用）。
     *
     * <p>与 {@link #create(MailboxAccountDraft)} 同口径：台账属上层，本模块只表达意图。</p>
     *
     * @param accountId 账号标识
     * @return 是否删除成功；实现不支持写入返回 {@code false}
     */
    default boolean delete(String accountId) {
        return false;
    }

    /**
     * 取密钥库条目的公开字段（短信通道引用 {@code config.secretId} 时用）。
     *
     * <p>明文密钥仍走 {@link #secretRefSecret(String)}；两个方法分开，避免调用方顺手把明文带进日志。</p>
     *
     * @param secretId 密钥条目标识
     * @return 条目视图；不存在或实现不支持返回 {@code null}
     */
    default MailboxSecretRef secretRef(String secretId) {
        return null;
    }

    /**
     * 取密钥库条目的明文密钥。
     *
     * @param secretId 密钥条目标识
     * @return 明文；不存在或实现不支持返回 {@code null}
     */
    default String secretRefSecret(String secretId) {
        return null;
    }

    /**
     * 新账号登记入参。
     *
     * @param code     账号编码（业务唯一）
     * @param name     展示名
     * @param kind     账号种类（EMAIL / SMS / PHONE）
     * @param vendor   服务商标识
     * @param username 登录名 / 邮箱地址
     * @param secret   明文凭据（由上层负责加密落库）
     * @param endpoint 服务地址
     * @param config   扩展配置
     * @param status   状态（1 启用）
     */
    record MailboxAccountDraft(
            String code,
            String name,
            String kind,
            String vendor,
            String username,
            String secret,
            String endpoint,
            Map<String, Object> config,
            Integer status) {
    }
}
