package com.chua.starter.account.channel.view;

import com.chua.starter.account.channel.store.SysAccountChannel;

import java.util.List;
import java.util.Map;

/**
 * 渠道列表的消费方展示扩展，不写入渠道资产或改变基础查询与过滤。
 *
 * <p>单行扩展在基础响应投影后执行，列表扩展在全部持久化行处理后执行。
 * 详情接口不调用本扩展，避免列表中的虚拟条目改变详情语义。</p>
 *
 * @author CH
 */
public interface AccountChannelCatalogContributor {

    /**
     * 补充当前列表项的消费方展示。
     * @param provider 已通过目录过滤的渠道行，只读使用
     * @param response 当前行的基础响应
     */
    default void contributeItem(SysAccountChannel provider, Map<String, Object> response) {
    }

    /**
     * 在持久化目录处理后补充运行时虚拟条目。
     * @param items 按原资产顺序构造的响应列表
     */
    default void contributeCatalog(List<Map<String, Object>> items) {
    }
}
