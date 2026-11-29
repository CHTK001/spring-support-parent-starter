package com.chua.starter.sso.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.chua.starter.entity.system.SysUserThirdParty;
import com.chua.starter.sso.mapper.SysUserThirdPartyMapper;
import com.chua.starter.sso.service.SysUserThirdPartyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 用户第三方账号绑定服务实现
 *
 * @since 4.0.0.42
 * @author CH
 */
@Service
public class SysUserThirdPartyServiceImpl extends ServiceImpl<SysUserThirdPartyMapper,
    SysUserThirdParty> implements SysUserThirdPartyService {

    @Override
    /**
     * 列表by用户id
    */
    public List<SysUserThirdParty> listByUserId(Integer userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        return list(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserId, userId));
    }

    @Override
    /**
     * 列表by用户id和类型
    */
    public List<SysUserThirdParty> listByUserIdAndType(Integer userId, String type) {
        if (userId == null || type == null) {
            return Collections.emptyList();
        }
        return list(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserId, userId)
                .eq(SysUserThirdParty::getSysUserThirdPartyType, type));
    }

    @Override
    /**
     * 获取bythirdpartyuid
    */
    public SysUserThirdParty getByThirdPartyUid(String type, String uid) {
        if (type == null || uid == null) {
            return null;
        }
        return getOne(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserThirdPartyType, type)
                .eq(SysUserThirdParty::getSysUserThirdPartyUid, uid)
                .last("LIMIT 1"));
    }

    @Override
    public SysUserThirdParty getByThirdPartyValue(String type, String value) {
        if (type == null || value == null) {
            return null;
        }
        return getOne(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserThirdPartyType, type)
                .eq(SysUserThirdParty::getSysUserThirdPartyValue, value));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bindMiniAppByValue(String type, String name, String value, String uid) {
        throw new UnsupportedOperationException("绑定必须提供已验证的本地用户身份，请使用身份绑定服务");
    }

    @Override
    @Transactional(isolation = Isolation.SERIALIZABLE, rollbackFor = Exception.class)
    /**
     * 绑定
     *
     * @param record record
     * @return bind的结果
     */
    public SysUserThirdParty bind(SysUserThirdParty record) {
        if (record == null || record.getSysUserId() == null || record.getSysUserId() <= 0
                || record.getSysUserThirdPartyType() == null || record.getSysUserThirdPartyType().isBlank()
                || record.getSysUserThirdPartyUid() == null || record.getSysUserThirdPartyUid().isBlank()) {
            return null;
        }
        var identities = list(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserThirdPartyType, record.getSysUserThirdPartyType())
                .eq(SysUserThirdParty::getSysUserThirdPartyUid, record.getSysUserThirdPartyUid())
                .last("FOR UPDATE"));
        if (identities.size() > 1) {
            throw new IllegalStateException("第三方身份存在重复绑定，请联系管理员");
        }
        var userBindings = list(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserId, record.getSysUserId())
                .eq(SysUserThirdParty::getSysUserThirdPartyType, record.getSysUserThirdPartyType())
                .last("FOR UPDATE"));
        if (userBindings.size() > 1 || userBindings.stream().anyMatch(binding ->
                !record.getSysUserThirdPartyUid().equals(binding.getSysUserThirdPartyUid()))) {
            throw new IllegalStateException("当前账号已绑定该平台的其他身份，请先解绑");
        }
        SysUserThirdParty existing = identities.isEmpty() ? null : identities.getFirst();
        if (existing != null) {
            if (!record.getSysUserId().equals(existing.getSysUserId())) {
                return null;
            }
            existing.setSysUserThirdPartyName(record.getSysUserThirdPartyName());
            if (record.getSysUserThirdPartyValue() != null) {
                existing.setSysUserThirdPartyValue(record.getSysUserThirdPartyValue());
            }
            existing.setUpdateTime(LocalDateTime.now());
            boolean ok = updateById(existing);
            return ok ? existing : null;
        }
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        boolean ok = save(record);
        return ok ? record : null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /**
     * 解绑
     *
     * @param id id
     * @return unbind的结果
     */
    public boolean unbind(Integer id) {
        if (id == null) {
            return false;
        }
        return removeById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /**
     * 解绑全部
     *
     * @param userId 用户id
     * @return unbind全部的结果
     */
    public int unbindAll(Integer userId) {
        if (userId == null) {
            return 0;
        }
        return baseMapper.delete(Wrappers.<SysUserThirdParty>lambdaQuery()
                .eq(SysUserThirdParty::getSysUserId, userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /**
     * 更新值
     *
     * @param id id
     * @param newValue 新值
     * @return 更新值的结果
     */
    public boolean updateValue(Integer id, String newValue) {
        if (id == null) {
            return false;
        }
        SysUserThirdParty update = new SysUserThirdParty();
        update.setSysUserThirdPartyId(id);
        update.setSysUserThirdPartyValue(newValue);
        update.setUpdateTime(LocalDateTime.now());
        return updateById(update);
    }
}
