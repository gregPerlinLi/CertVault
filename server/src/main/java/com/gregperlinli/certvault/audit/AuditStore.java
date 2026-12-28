package com.gregperlinli.certvault.audit;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * Persistence of audit entries. Entries are only appended; the only update is the
 * counter of a merged login failure.
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Component
public class AuditStore {

    @Resource
    AuditLogMapper auditLogMapper;

    public void insert(AuditLog entry) {
        auditLogMapper.insert(entry);
    }

    /**
     * The newest merged login failure for this IP and account still inside the window, from any replica
     *
     * @return the entry, or {@code null}
     */
    public AuditLog openLoginFailure(String ip, String account, java.time.LocalDateTime since) {
        return auditLogMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<AuditLog>()
                .select("uuid", "created_at", "detail")
                .eq("action", AuditAction.LOGIN_FAILED.name())
                .ge("created_at", since)
                .eq(ip != null, "ip", ip)
                .isNull(ip == null, "ip")
                .eq("target_id", account)
                .orderByDesc("created_at")
                .last("LIMIT 1"), false);
    }

    public void updateDetail(String uuid, String detail) {
        auditLogMapper.update(null, new UpdateWrapper<AuditLog>().eq("uuid", uuid).set("detail", detail));
    }
}
