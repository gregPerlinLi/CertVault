package com.gregperlinli.certvault.audit;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Records an audit entry for every call of a method annotated with {@link Audited}
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Aspect
@Component
@Slf4j
public class AuditAspect {

    private static final ExpressionParser PARSER = new SpelExpressionParser();

    private static final ParameterNameDiscoverer NAMES = new DefaultParameterNameDiscoverer();

    private static final Map<String, Expression> CACHE = new ConcurrentHashMap<>();

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditTargets auditTargets;

    private record Pending(Object item, AuditTarget target, Integer subjectUid) {
    }

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        StandardEvaluationContext context;
        List<Pending> pending;
        try {
            context = context(pjp);
            pending = before(audited, context);
        } catch ( Exception e ) {
            log.error("Failed to prepare audit entry {}: {}", audited.value(), e.getMessage(), e);
            return pjp.proceed();
        }

        Object result;
        try {
            result = pjp.proceed();
        } catch ( Throwable t ) {
            record(audited, context, pending, null, t);
            throw t;
        }
        if ( audited.required() && success(result) ) {
            try {
                for ( AuditEvent event : events(audited, context, pending, result, null) ) {
                    auditRecorder.recordRequired(event);
                }
            } catch ( Exception e ) {
                log.error("Refusing {}: the audit entry could not be stored: {}", audited.value(), e.getMessage(), e);
                return new ResultVO<>(ResultStatusCodeConstant.SERVER_ERROR.getResultCode(),
                        "The operation was refused because it could not be audited.");
            }
            return result;
        }
        record(audited, context, pending, result, null);
        return result;
    }

    private void record(Audited audited, StandardEvaluationContext context, List<Pending> pending,
                        Object result, Throwable error) {
        try {
            for ( AuditEvent event : events(audited, context, pending, result, error) ) {
                auditRecorder.record(event);
            }
        } catch ( Exception e ) {
            log.error("Failed to record audit entry {}: {}", audited.value(), e.getMessage(), e);
        }
    }

    /**
     * Resolve targets before the call, so names and owners of deleted objects are captured
     */
    private List<Pending> before(Audited audited, StandardEvaluationContext context) {
        List<Object> items = new ArrayList<>();
        if ( !audited.each().isEmpty() ) {
            Object collection = eval(audited.each(), context);
            if ( collection instanceof Collection<?> c ) {
                items.addAll(c);
            }
        } else {
            items.add(null);
        }
        List<Pending> pending = new ArrayList<>(items.size());
        for ( Object item : items ) {
            context.setVariable("it", item);
            AuditTarget target = audited.target().isEmpty() ? null
                    : auditTargets.resolve(audited.type(), string(eval(audited.target(), context)));
            Integer subjectUid = audited.subject().isEmpty() ? null
                    : auditTargets.uid(string(eval(audited.subject(), context)));
            pending.add(new Pending(item, target, subjectUid));
        }
        return pending;
    }

    private List<AuditEvent> events(Audited audited, StandardEvaluationContext context, List<Pending> pending,
                                    Object result, Throwable error) {
        context.setVariable("result", result);
        boolean ok = error == null && success(result);
        Integer code = error != null ? code(error)
                : result instanceof ResultVO<?> vo ? vo.getCode() : ResultStatusCodeConstant.SUCCESS.getResultCode();
        String message = error != null ? error.getMessage()
                : result instanceof ResultVO<?> vo ? vo.getMsg() : null;

        List<AuditEvent> events = new ArrayList<>(pending.size());
        for ( Pending p : pending ) {
            context.setVariable("it", p.item());
            context.setVariable("target", p.target());
            AuditAction action = audited.value();
            if ( !audited.action().isEmpty() ) {
                Object name = eval(audited.action(), context);
                if ( name != null ) {
                    action = AuditAction.valueOf(name.toString());
                }
            }
            AuditTarget target = p.target();
            if ( ok && !audited.targetAfter().isEmpty() ) {
                target = auditTargets.resolve(audited.type(), string(eval(audited.targetAfter(), context)));
            } else if ( ok && target != null && target.ownerUid() == null && target.name() == null ) {
                // Created by the call: resolve again
                target = auditTargets.resolve(target.type(), target.id());
            }
            AuditEvent event = AuditEvent.of(action).outcome(ok, code, message);
            if ( p.subjectUid() != null ) {
                event.subject(p.subjectUid());
            }
            event.target(target);
            if ( target == null && !audited.targetAfter().isEmpty() ) {
                event.target(audited.type(), null, null);
            }
            for ( String entry : audited.detail() ) {
                int eq = entry.indexOf('=');
                String key = entry.substring(0, eq).trim();
                try {
                    event.detail(key, plain(eval(entry.substring(eq + 1), context)));
                } catch ( Exception e ) {
                    log.debug("Audit detail {} of {} not available: {}", key, action, e.getMessage());
                }
            }
            if ( p.item() != null && pending.size() > 1 ) {
                event.detail("batch", pending.size());
            }
            events.add(event);
        }
        return events;
    }

    private StandardEvaluationContext context(ProceedingJoinPoint pjp) {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        String[] names = NAMES.getParameterNames(method);
        Object[] args = pjp.getArgs();
        StandardEvaluationContext context = new StandardEvaluationContext();
        if ( names != null ) {
            for ( int i = 0; i < names.length && i < args.length; i++ ) {
                context.setVariable(names[i], args[i]);
            }
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if ( authentication != null && authentication.getPrincipal() instanceof CertVaultPrincipal principal ) {
            context.setVariable("actor", principal.username());
        }
        return context;
    }

    private static Object eval(String expression, StandardEvaluationContext context) {
        return CACHE.computeIfAbsent(expression, PARSER::parseExpression).getValue(context);
    }

    private static boolean success(Object result) {
        return !(result instanceof ResultVO<?> vo) || Objects.equals(vo.getCode(), ResultStatusCodeConstant.SUCCESS.getResultCode());
    }

    private static Integer code(Throwable error) {
        if ( error instanceof AuthorizationDeniedException ) {
            return ResultStatusCodeConstant.FORBIDDEN.getResultCode();
        }
        try {
            Object code = error.getClass().getMethod("getCode").invoke(error);
            if ( code instanceof Integer i ) {
                return i;
            }
        } catch ( Exception ignored ) {
            // not a business exception
        }
        return ResultStatusCodeConstant.SERVER_ERROR.getResultCode();
    }

    private static String string(Object value) {
        return value == null ? null : value.toString();
    }

    /**
     * Keep detail values JSON friendly (JsonNode values become plain strings)
     */
    private static Object plain(Object value) {
        if ( value == null || value instanceof Number || value instanceof Boolean || value instanceof String ) {
            return value;
        }
        if ( value instanceof Collection<?> c ) {
            return c.stream().map(AuditAspect::plain).toList();
        }
        if ( value instanceof tools.jackson.databind.JsonNode node ) {
            return node.isValueNode() ? node.asString() : node.toString();
        }
        return value.toString();
    }
}
