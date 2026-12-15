package com.chua.starter.common.support.api.hotupdate;

import com.chua.common.support.spi.annotations.Spi;

/**
 * 热更新加载初始化器 SPI：装配期把资源载入内存并对齐快照。
 *
 * <p>由 {@link HotUpdateFlow} 在首次刷新前调用一次（幂等：重复 init 不重复载入）。
 * 默认实现负责策略文件/内存镜像的对齐；业务模块需要自己的载入步骤时
 * 以 {@code @Spi} 名注册实现并登记索引，Flow 按名取用。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("hotupdate-loader")
public interface HotUpdateLoaderInitializer {

    /**
     * SPI 名（索引与按名取用共用）。
     */
    String SPI_NAME = "hotupdate-loader";

    /**
     * 初始化：载入资源并返回对齐后的快照。
     *
     * @param assetId 更新资源标识
     * @return 对齐后的配置资源（可为空资源）
     */
    HotUpdateConfigAsset init(String assetId);
}
