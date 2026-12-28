package com.gregperlinli.certvault.audit;

import java.lang.annotation.*;

/**
 * Record an audit log entry for a controller method.
 * <p>
 * Expressions are SpEL, evaluated against the method arguments (by name) plus:
 * {@code #it} (current element when {@link #each()} is set), {@code #result} (return value, after the call),
 * {@code #target} (the resolved target, see {@link AuditTarget}) and {@code #actor} (current username).
 * The outcome is taken from the returned {@code ResultVO} code or from the thrown exception.
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    /**
     * Action
     */
    AuditAction value();

    /**
     * Optional expression returning an {@link AuditAction} name that overrides {@link #value()}
     */
    String action() default "";

    /**
     * Target type
     */
    AuditTargetType type() default AuditTargetType.NONE;

    /**
     * Target id, evaluated before the call
     */
    String target() default "";

    /**
     * Target id, evaluated after a successful call (for created objects)
     */
    String targetAfter() default "";

    /**
     * Username of the affected user, when it is not the owner of the target (e.g. CA bindings)
     */
    String subject() default "";

    /**
     * Detail entries as {@code key=expression}, evaluated after the call. Never put secrets here.
     */
    String[] detail() default {};

    /**
     * Collection expression: one entry is recorded per element (batch operations)
     */
    String each() default "";

    /**
     * Write the entry synchronously and fail the request when it cannot be stored
     */
    boolean required() default false;
}
