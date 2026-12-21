package com.chua.starter.mybatis.interceptor;

import com.chua.starter.mybatis.annotations.Audit;
import com.chua.starter.mybatis.event.MybatisAuditEvent;
import com.chua.starter.mybatis.properties.MybatisAuditProperties;
import com.chua.common.support.reflection.ReflectUtils;
import com.chua.starter.datasource.support.DataSourceContextSupport;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static com.chua.starter.logger.constant.MdcConstant.TRACE_ID;

/**
 * Publishes audit events for selected MyBatis mapped statements.
 */
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class, CacheKey.class, BoundSql.class}),
        @Signature(type = Executor.class, method = "queryCursor", args = {MappedStatement.class, Object.class, RowBounds.class})
})
public class MybatisAuditInterceptor implements Interceptor {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final ApplicationEventPublisher eventPublisher;
    private final MybatisAuditProperties properties;
    private final ConcurrentMap<String, AuditMetadata> auditMetadata = new ConcurrentHashMap<>();

    /**
     * Creates the audit interceptor.
     *
     * @param eventPublisher Spring event publisher
     * @param properties global audit settings
     */
    public MybatisAuditInterceptor(ApplicationEventPublisher eventPublisher, MybatisAuditProperties properties) {
        this.eventPublisher = eventPublisher;
        this.properties = properties;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object[] args = invocation.getArgs();
        if (args == null || args.length == 0 || !(args[0] instanceof MappedStatement statement)) {
            return invocation.proceed();
        }

        AuditDecision decision = decide(statement);
        if (!decision.audit) {
            return invocation.proceed();
        }

        long start = System.nanoTime();
        Object result = null;
        Throwable failure = null;
        try {
            result = invocation.proceed();
            return result;
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            publish(statement, decision.description, result, failure, (System.nanoTime() - start) / 1_000_000L);
        }
    }

    private AuditDecision decide(MappedStatement statement) {
        String statementId = statement.getId();
        if (!properties.isEnabled() || excluded(statementId)) {
            return AuditDecision.SKIP;
        }
        AuditMetadata metadata = auditMetadata.computeIfAbsent(statementId, this::findAudit);
        if (metadata.excluded) {
            return AuditDecision.SKIP;
        }
        if (!metadata.annotated) {
            return new AuditDecision(properties.isIncludeUnannotated(), "");
        }
        if (properties.isForce() || metadata.force) {
            return new AuditDecision(true, metadata.description);
        }
        return new AuditDecision(metadata.enabled, metadata.description);
    }

    private boolean excluded(String statementId) {
        List<String> statementPatterns = properties.getExcludeStatements();
        if (statementPatterns != null) {
            for (String pattern : statementPatterns) {
                if (StringUtils.hasText(pattern) && PATH_MATCHER.match(pattern, statementId)) {
                    return true;
                }
            }
        }
        String packageName = statementId;
        int separator = statementId.lastIndexOf('.');
        if (separator > 0) {
            packageName = statementId.substring(0, separator);
        }
        List<String> packagePrefixes = properties.getExcludePackages();
        if (packagePrefixes != null) {
            for (String prefix : packagePrefixes) {
                if (StringUtils.hasText(prefix) && (packageName.equals(prefix) || packageName.startsWith(prefix + "."))) {
                    return true;
                }
            }
        }
        return false;
    }

    private AuditMetadata findAudit(String statementId) {
        int separator = statementId.lastIndexOf('.');
        if (separator < 1 || separator == statementId.length() - 1) {
            return AuditMetadata.NONE;
        }
        String typeName = statementId.substring(0, separator);
        String methodName = statementId.substring(separator + 1);
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = MybatisAuditInterceptor.class.getClassLoader();
        }
        try {
            Class<?> mapperType = ReflectUtils.forNameWithoutInit(typeName, classLoader);
            if (mapperType == null) {
                return AuditMetadata.NONE;
            }
            Audit typeAudit = ReflectUtils.findClassAnnotation(mapperType, Audit.class);
            Audit methodAudit = ReflectUtils.findMethodAnnotation(mapperType, methodName, Audit.class);
            Audit selected = methodAudit != null ? methodAudit : typeAudit;
            return selected == null
                    ? AuditMetadata.NONE
                    : new AuditMetadata(true, selected.enabled(), selected.force(), selected.exclude(), selected.value());
        } catch (LinkageError ignored) {
            return AuditMetadata.NONE;
        }
    }

    private void publish(MappedStatement statement, String description, Object result, Throwable failure, long elapsedMs) {
        String commandType = statement.getSqlCommandType() == null ? "" : statement.getSqlCommandType().name();
        int resultCount = result instanceof Number number
                ? number.intValue()
                : result instanceof Collection<?> collection ? collection.size() : -1;
        String dataSource = DataSourceContextSupport.getDbType();
        try {
            eventPublisher.publishEvent(new MybatisAuditEvent(
                    this,
                    statement.getId(),
                    commandType,
                    operationName(statement.getId()),
                    resultCount,
                    elapsedMs,
                    failure == null,
                    failure == null ? "" : failure.getClass().getName(),
                    description,
                    MDC.get(TRACE_ID),
                    dataSource == null ? "" : dataSource
            ));
        } catch (RuntimeException | LinkageError ignored) {
            // Audit delivery must not change the result of a business statement.
        }
    }

    private String operationName(String statementId) {
        int separator = statementId.lastIndexOf('.');
        return separator < 0 ? statementId : statementId.substring(separator + 1);
    }

    private record AuditDecision(boolean audit, String description) {
        private static final AuditDecision SKIP = new AuditDecision(false, "");
    }

    private record AuditMetadata(boolean annotated, boolean enabled, boolean force, boolean excluded, String description) {
        private static final AuditMetadata NONE = new AuditMetadata(false, false, false, false, "");
    }
}
