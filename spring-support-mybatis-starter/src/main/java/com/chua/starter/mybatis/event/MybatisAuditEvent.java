package com.chua.starter.mybatis.event;

import org.springframework.context.ApplicationEvent;

/**
 * Audit event published after a MyBatis mapped statement completes.
 * The event deliberately excludes bound parameters and SQL values.
 */
public class MybatisAuditEvent extends ApplicationEvent {

    private final String statementId;
    private final String commandType;
    private final String operation;
    private final int resultCount;
    private final long elapsedMs;
    private final boolean success;
    private final String errorType;
    private final String description;
    private final String traceId;
    private final String dataSource;

    /**
     * Creates an audit event.
     *
     * @param source event source
     * @param statementId fully qualified mapped statement ID
     * @param commandType MyBatis SQL command type
     * @param operation mapper method name
     * @param resultCount affected rows for writes, returned row count for list queries, or -1 when unavailable
     * @param elapsedMs statement execution duration in milliseconds
     * @param success whether statement execution succeeded
     * @param errorType exception class name on failure, otherwise an empty string
     * @param description annotation description, otherwise an empty string
     * @param traceId current trace ID, if present
     */
    public MybatisAuditEvent(Object source,
                             String statementId,
                             String commandType,
                             String operation,
                             int resultCount,
                             long elapsedMs,
                             boolean success,
                             String errorType,
                             String description,
                             String traceId) {
        this(source, statementId, commandType, operation, resultCount, elapsedMs, success,
                errorType, description, traceId, "");
    }

    /**
     * Creates an audit event with the selected logical data source.
     *
     * @param source event source
     * @param statementId fully qualified mapped statement ID
     * @param commandType MyBatis SQL command type
     * @param operation mapper method name
     * @param resultCount affected rows or returned row count, or -1 when unavailable
     * @param elapsedMs statement execution duration in milliseconds
     * @param success whether statement execution succeeded
     * @param errorType exception class name on failure, otherwise an empty string
     * @param description annotation description, otherwise an empty string
     * @param traceId current trace ID, if present
     * @param dataSource selected logical data source name, if present
     */
    public MybatisAuditEvent(Object source,
                             String statementId,
                             String commandType,
                             String operation,
                             int resultCount,
                             long elapsedMs,
                             boolean success,
                             String errorType,
                             String description,
                             String traceId,
                             String dataSource) {
        super(source);
        this.statementId = statementId;
        this.commandType = commandType;
        this.operation = operation;
        this.resultCount = resultCount;
        this.elapsedMs = elapsedMs;
        this.success = success;
        this.errorType = errorType;
        this.description = description;
        this.traceId = traceId;
        this.dataSource = dataSource;
    }

    /** @return fully qualified mapped statement ID */
    public String getStatementId() {
        return statementId;
    }

    /** @return MyBatis SQL command type */
    public String getCommandType() {
        return commandType;
    }

    /** @return mapper method name */
    public String getOperation() {
        return operation;
    }

    /** @return affected rows or available result count; -1 when unavailable */
    public int getResultCount() {
        return resultCount;
    }

    /** @return statement execution duration in milliseconds */
    public long getElapsedMs() {
        return elapsedMs;
    }

    /** @return whether statement execution succeeded */
    public boolean isSuccess() {
        return success;
    }

    /** @return exception class name on failure, otherwise an empty string */
    public String getErrorType() {
        return errorType;
    }

    /** @return annotation description, otherwise an empty string */
    public String getDescription() {
        return description;
    }

    /** @return current trace ID, if present */
    public String getTraceId() {
        return traceId;
    }

    /** @return selected logical data source name, or an empty string when no route is active */
    public String getDataSource() {
        return dataSource;
    }
}
