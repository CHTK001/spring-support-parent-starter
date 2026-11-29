package com.chua.starter.sso.service;

import com.chua.common.support.utils.StringUtils;
import com.chua.starter.entity.system.SysUser;
import com.chua.starter.entity.system.SysUserThirdParty;
import com.chua.starter.sso.support.ThirdPartyPendingBindStore.PendingBind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 本地账号验证与身份绑定事务；正式登录结果只能在事务提交后签发。 */
@Service
@RequiredArgsConstructor
public class ThirdPartyBindingService {
    private final SsoLoginBridge bridge;
    private final SysUserThirdPartyService bindings;

    /** 已验证的外部身份只允许关联到通过口令校验的账号。 */
    @Transactional(isolation = Isolation.SERIALIZABLE, rollbackFor = Exception.class)
    public SysUser complete(PendingBind pending, String username, String password) {
        SysUser user = bridge.findByUsername(username);
        if (user == null || !bridge.verifyPassword(user, password)) {
            throw new IllegalArgumentException("账号或密码错误");
        }
        if ("phone".equals(pending.extLoginType())) {
            if (!bridge.bindVerifiedPhone(user, pending.uid())) {
                throw new IllegalArgumentException("手机号已被使用或当前账号已绑定其他手机号");
            }
            return user;
        }
        SysUserThirdParty binding = new SysUserThirdParty();
        binding.setSysUserId(user.getSysUserId());
        binding.setSysUserThirdPartyType(pending.bindType());
        binding.setSysUserThirdPartyUid(pending.uid());
        binding.setSysUserThirdPartyName(StringUtils.defaultString(
                StringUtils.isNotBlank(pending.username()) ? pending.username() : pending.nickname(), pending.bindType()));
        binding.setSysUserThirdPartyValue(pending.email());
        if (bindings.bind(binding) == null) {
            throw new IllegalStateException("第三方账号绑定未完成");
        }
        boolean changed = false;
        if (StringUtils.isBlank(user.getSysUserAvatar()) && StringUtils.isNotBlank(pending.avatar())) {
            user.setSysUserAvatar(pending.avatar());
            changed = true;
        }
        if (StringUtils.isBlank(user.getSysUserEmail()) && StringUtils.isNotBlank(pending.email())) {
            user.setSysUserEmail(pending.email());
            changed = true;
        }
        if (changed) {
            bridge.updateUser(user);
        }
        return user;
    }
}
