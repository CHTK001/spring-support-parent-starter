package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;

import java.util.Map;

/**
 * 模型资产写入前的元数据补全契约，消费方不得在此写入渠道资产。
 */
public interface AccountChannelModelMetadataContributor {

    /**
     * 只补全调用方尚未配置的模型元数据，持久化仍由账号模块统一完成。
     *
     * @param provider 渠道
     * @param model 待写入的模型
     * @return 是否补全了字段
     */
    boolean enrichFromMetrics(SysAccountChannel provider, SysAccountChannelModel model);

    /**
     * 给导入的上游指标补充宿主目录信息，持久化与变化判定仍由账号模块完成。
     * @param provider 渠道
     * @param model 待补全模型
     * @param current 当前行内指标
     * @param metrics 上游真实指标
     * @param capturedAt 采集时间
     * @return 是否已使用宿主指标目录完成补全；未处理时使用账号模块的基础映射
     */
    default boolean enrichFromUpstream(SysAccountChannel provider, SysAccountChannelModel model,
                                       Map<String, Object> current, Map<String, Object> metrics, long capturedAt) {
        return false;
    }
}
