package com.chua.starter.datalake.configuration;

import com.chua.datalake.support.lookup.ServiceLookup;
import org.springframework.beans.factory.ListableBeanFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 基于 Spring 容器的服务查找。
 *
 * <p>只在 {@code CollectorManager.start()}（上下文就绪后）调用，避免在 Bean
 * 创建阶段提前实例化采集器导致循环依赖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class SpringServiceLookup implements ServiceLookup {

    /**
     * Bean 工厂。
     */
    private final ListableBeanFactory beanFactory;

    /**
     * 构造查找器。
     *
     * @param beanFactory Bean 工厂
     */
    public SpringServiceLookup(ListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public <T> List<T> getServices(Class<T> type) {
        if (beanFactory == null) {
            return Collections.emptyList();
        }
        Map<String, T> beans = beanFactory.getBeansOfType(type, true, false);
        return beans == null || beans.isEmpty() ? Collections.emptyList() : List.copyOf(beans.values());
    }
}
