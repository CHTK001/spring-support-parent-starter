package com.chua.starter.mybatis.annotations;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Controls whether a MyBatis mapped statement publishes an audit event.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audit {

    /**
     * Whether this mapped statement is audited when auditing is enabled.
     *
     * @return true to audit
     */
    boolean enabled() default true;

    /**
     * Whether this annotation forces auditing even when {@link #enabled()} is false.
     *
     * @return true to force auditing
     */
    boolean force() default false;

    /**
     * Whether this annotation excludes the statement from auditing.
     * This setting has priority over the global force option.
     *
     * @return true to exclude this statement
     */
    boolean exclude() default false;

    /**
     * Optional business description included in the audit event.
     *
     * @return description
     */
    String value() default "";
}
