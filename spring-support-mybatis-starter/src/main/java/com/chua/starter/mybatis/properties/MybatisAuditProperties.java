package com.chua.starter.mybatis.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings for MyBatis mapped-statement audit event publication.
 */
@Data
@ConfigurationProperties(prefix = MybatisPlusProperties.PRE + ".audit")
public class MybatisAuditProperties {

    /** Whether audit events are published. */
    private boolean enabled = true;

    /** Whether statements without {@link com.chua.starter.mybatis.annotations.Audit} are audited. */
    private boolean includeUnannotated = false;

    /** Whether annotation opt-outs are overridden. */
    private boolean force = false;

    /** Statement ID glob patterns excluded from auditing. */
    private List<String> excludeStatements = new ArrayList<>();

    /** Mapper package prefixes excluded from auditing. */
    private List<String> excludePackages = new ArrayList<>();
}
