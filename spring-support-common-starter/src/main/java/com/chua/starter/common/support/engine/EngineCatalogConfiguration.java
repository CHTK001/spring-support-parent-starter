package com.chua.starter.common.support.engine;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * 能力门户自动配置。
 *
 * <p>common-starter 的组件扫描只覆盖 {@code com.chua.starter.common.support.service}，
 * 因此控制器必须在自动配置里显式导入，否则端点静默不存在（表现是 404
 * {@code S0503C0000 资源不存在}）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@Import(EngineCatalogController.class)
public class EngineCatalogConfiguration {
}
