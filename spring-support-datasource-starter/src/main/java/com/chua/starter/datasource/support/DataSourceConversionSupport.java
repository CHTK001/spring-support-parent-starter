package com.chua.starter.datasource.support;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.datasource.support.engine.DataSourceConversion;
import org.springframework.beans.factory.BeanFactory;

/**
 * 数据源转换器取用入口：优先尊重宿主 Bean，其余查询当前 SPI 注册视图。
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class DataSourceConversionSupport {

    /** 工具类不实例化。 */
    private DataSourceConversionSupport() { }

    /**
     * 解析转换器，不缓存扩展对象或未命中结果。
     *
     * @param beanFactory 可自定义转换器的 Bean 工厂
     * @param beanName 自定义转换器 Bean 名
     * @param type 转换器类型
     * @return 当前可用的转换器
     * @throws IllegalStateException 未安装对应实现或按名解析得到其他类型
     */
    public static DataSourceConversion resolve(BeanFactory beanFactory, String beanName, String type) {
        DataSourceConversion conversion = beanFactory.containsBean(beanName)
                ? beanFactory.getBean(beanName, DataSourceConversion.class)
                : ServiceProvider.of(DataSourceConversion.class).getExtension(type);
        // 按名未命中可能回落其他默认实现；不能把错误引擎当成指定类型使用。
        if (conversion == null || !type.equalsIgnoreCase(conversion.type())) {
            throw new IllegalStateException("未安装 " + type + " 数据源转换实现，请安装对应扩展");
        }
        return conversion;
    }
}
