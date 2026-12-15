package com.chua.starter.mybatis;

import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.config.RuntimeBeanReference;

/**
 * 为 MyBatis Mapper 的 {@link MapperFactoryBean} 补齐 {@code sqlSessionTemplate} 引用。
 *
 * <p>JVM 模式下 {@link MapperFactoryBean} 能在运行时按类型拿到会话模板；但 Spring AOT
 * 生成的 mapper Bean 定义只带 {@code mapperInterface}/{@code addToConfig} 两个属性，
 * Native 运行期因此报「Property 'sqlSessionFactory' or 'sqlSessionTemplate' are required」。
 * 这里在 Bean 定义阶段统一补一个按名字引用的 {@code sqlSessionTemplate}：
 * JVM 与 Native 行为一致，且不要求每个模块的 {@code @MapperScan} 都显式写 ref。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class MybatisMapperFactoryPostProcessor implements BeanFactoryPostProcessor {

    /**
     * 会话模板 Bean 名（MyBatis-Plus 自动配置的默认名称）。
     */
    private static final String TEMPLATE_BEAN = "sqlSessionTemplate";

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (!beanFactory.containsBeanDefinition(TEMPLATE_BEAN)) {
            return;
        }
        String[] names = beanFactory.getBeanDefinitionNames();
        for (String name : names) {
            BeanDefinition definition = beanFactory.getBeanDefinition(name);
            if (!(definition instanceof AbstractBeanDefinition abstractDefinition)) {
                continue;
            }
            if (!MapperFactoryBean.class.getName().equals(abstractDefinition.getBeanClassName())) {
                continue;
            }
            if (abstractDefinition.getPropertyValues().contains("sqlSessionTemplate")
                    || abstractDefinition.getPropertyValues().contains("sqlSessionFactory")) {
                continue;
            }
            abstractDefinition.getPropertyValues().add("sqlSessionTemplate", new RuntimeBeanReference(TEMPLATE_BEAN));
        }
    }
}
