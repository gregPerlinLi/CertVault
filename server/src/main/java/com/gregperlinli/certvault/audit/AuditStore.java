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

    public void updateDetail(String uuid, String detail) {
        auditLogMapper.update(null, new UpdateWrapper<AuditLog>().eq("uuid", uuid).set("detail", detail));
    }
}
