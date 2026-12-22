package com.chua.starter.mybatis.datasource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.chua.common.support.reflection.ReflectUtils;
import com.chua.starter.datasource.annotation.DS;
import com.chua.starter.datasource.properties.MultiDataSourceSettingProperties;
import com.chua.starter.datasource.support.DataSourceContextSupport;
import com.chua.starter.datasource.support.DynamicDataSourceAspect;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.*;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
   * 支持在 MyBatis 映射器 上解析 @DS。
   *
   * @author CH
   * @since 2026/4/2
   */
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, org.apache.ibatis.session
            .RowBounds.class, org.apache.ibatis.session.ResultHandler.class}),
         @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, org.apache.ibatis.session
             .RowBounds.class, org.apache.ibatis.session.ResultHandler.class, org.apache.ibatis.cache.CacheKey.class, org.apache.ibatis
             .mapping.BoundSql.class}),
         @Signature(type = Executor.class, method = "queryCursor", args = {MappedStatement.class, Object.class,
             org.apache.ibatis.session.RowBounds.class}),
 })
public class MapperDataSourceInterceptor implements Interceptor {
      /**
       * 日志
      */
    private static final Logger log = LoggerFactory.getLogger(MapperDataSourceInterceptor.class);

      /**
       * Application上下文
      */
    private final ApplicationContext applicationContext;
      /**
       * 属性
      */
    private final MultiDataSourceSettingProperties properties;
    private final Map<String, String> mapperDataSourceCache = new ConcurrentHashMap<>(); // 映射器数据源缓存

    /**
     * 构造 Mapper 数据源拦截器。
     *
     * @param applicationContext Spring 上下文
     * @param properties         多数据源配置属性
     */
    public MapperDataSourceInterceptor(ApplicationContext applicationContext,
                                       MultiDataSourceSettingProperties properties) {
        this.applicationContext = applicationContext;
        this.properties = properties;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object[] args = invocation.getArgs();
        if (args.length == 0 || !(args[0] instanceof MappedStatement mappedStatement)) {
            return invocation.proceed();
        }

        String mapperDataSource = mapperDataSourceCache.computeIfAbsent(mappedStatement.getId(), this::resolveMapperDataSource);
        if (!StringUtils.hasText(mapperDataSource)) {
            return invocation.proceed();
        }

        String originalDataSource = DataSourceContextSupport.getDbType();
        DynamicDataSourceAspect aspect = new DynamicDataSourceAspect();
        aspect.setApplicationContext(applicationContext);
        try {
            aspect.switchTo(mapperDataSource, properties);
            return invocation.proceed();
        } catch (Throwable ex) {
            log.debug("[MyBatis][DS] Mapper 数据源切换失败: {}", ex.getMessage());
            throw ex;
        } finally {
              /**
               * restore数据源。
               * @param originalDataSource 原始数据源
               */
            restoreDataSource(originalDataSource);
        }
    }

      /**
       * restore数据源。
       * @param originalDataSource 原始数据源
       */
    private void restoreDataSource(String originalDataSource) {
        if (StringUtils.hasText(originalDataSource)) {
            DataSourceContextSupport.setDbType(originalDataSource);
            return;
        }
        DataSourceContextSupport.clearDbType();
        DataSourceContextSupport.setDbType(DataSourceContextSupport.DEFAULT_DATASOURCE);
    }

      /**
       * resolve映射器数据源。
       * @param statementId 对账单标识
       * @return resolve映射器数据源的结果
       */
    private String resolveMapperDataSource(String statementId) {
        int lastDot = statementId.lastIndexOf('.');
        if (lastDot < 0) {
            return "";
        }

        String className = statementId.substring(0, lastDot);
        String methodName = statementId.substring(lastDot + 1);
        try {
            Class<?> mapperType = ReflectUtils.forName(className);
            if (mapperType == null) {
                log.debug("[MyBatis][DS] 未找到 Mapper 类型: {}", className);
                return "";
            }
            for (Method method : mapperType.getMethods()) {
                if (!method.getName().equals(methodName)) {
                    continue;
                }
                DS ds = AnnotatedElementUtils.findMergedAnnotation(method, DS.class);
                if (ds != null && StringUtils.hasText(ds.value())) {
                    return ds.value();
                }
            }

            DS ds = AnnotatedElementUtils.findMergedAnnotation(mapperType, DS.class);
            if (ds != null && StringUtils.hasText(ds.value())) {
                return ds.value();
            }
        } catch (Exception e) {
            log.debug("[MyBatis][DS] 解析 Mapper 类型异常: {}", className, e);
        }
        return "";
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
    }
}
