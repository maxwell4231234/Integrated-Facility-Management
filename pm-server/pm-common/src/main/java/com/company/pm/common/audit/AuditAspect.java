package com.company.pm.common.audit;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.util.JsonUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 审计切面：拦截 @AuditLog，记录操作人/模块/动作/目标/前后快照/IP。
 * 密码类字段统一脱敏，不落明文。
 */
@Aspect
@Component
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);
    private static final int MAX_JSON = 4000;

    private final AuditStore auditStore;

    public AuditAspect(AuditStore auditStore) {
        this.auditStore = auditStore;
    }

    @Around("@annotation(auditLog)")
    public Object around(ProceedingJoinPoint pjp, AuditLog auditLog) throws Throwable {
        long start = System.currentTimeMillis();
        try {
            Object result = pjp.proceed();
            record(pjp, auditLog, result, true);
            return result;
        } catch (Throwable t) {
            record(pjp, auditLog, null, false);
            throw t;
        } finally {
            AuditContext.clear();
            log.debug("audit {}#{} 耗时 {}ms", auditLog.module(), auditLog.action(),
                    System.currentTimeMillis() - start);
        }
    }

    private void record(ProceedingJoinPoint pjp, AuditLog ann, Object result, boolean success) {
        try {
            LoginUser user = UserContext.get();
            AuditEntry e = new AuditEntry();
            if (user != null) {
                e.setUserId(user.getId());
                e.setUserName(user.getRealName() != null ? user.getRealName() : user.getUsername());
            }
            e.setModule(ann.module());
            e.setAction(success ? ann.action() : ann.action() + "[FAILED]");
            e.setTargetType(ann.target());

            MethodSignature sig = (MethodSignature) pjp.getSignature();
            Object[] args = pjp.getArgs();
            String[] names = sig.getParameterNames();
            String before = AuditContext.takeBefore();
            String after = AuditContext.takeAfter();
            Long auditTarget = AuditContext.takeTargetId();

            List<Object> body = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                Object a = args[i];
                if (a == null) {
                    continue;
                }
                String n = names != null && i < names.length ? names[i] : "";
                if (a instanceof HttpServletRequest || a instanceof org.springframework.web.multipart.MultipartFile) {
                    continue;
                }
                if (auditTarget == null && ("id".equals(n) || n.toLowerCase().endsWith("id")) && a instanceof Number) {
                    auditTarget = ((Number) a).longValue();
                }
                body.add(a);
            }
            e.setBeforeJson(before);
            e.setAfterJson(after != null ? after : JsonUtils.toJsonQuietly(redact(body), MAX_JSON));
            e.setTargetId(auditTarget);
            e.setIp(clientIp());
            auditStore.save(e);
        } catch (Exception ex) {
            log.warn("写审计日志失败: {}", ex.getMessage());
        }
    }

    /** 把 password / pwd / secret 类字段脱敏 */
    private Object redact(List<Object> body) {
        List<Object> out = new ArrayList<>();
        for (Object o : body) {
            Map<String, Object> m = JsonUtils.toMap(o);
            if (m.isEmpty()) {
                out.add(o);
                continue;
            }
            m.replaceAll((k, v) -> {
                String lk = k.toLowerCase();
                if (lk.contains("password") || lk.contains("pwd") || lk.contains("secret")) {
                    return "******";
                }
                return v;
            });
            out.add(m);
        }
        return out.size() == 1 ? out.get(0) : out;
    }

    private String clientIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        HttpServletRequest req = attrs.getRequest();
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) {
            return xf.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
