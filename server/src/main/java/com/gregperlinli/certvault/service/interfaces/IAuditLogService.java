package com.gregperlinli.certvault.service.interfaces;

import com.baomidou.mybatisplus.spring.service.IService;
import com.gregperlinli.certvault.domain.dto.AuditFilter;
import com.gregperlinli.certvault.domain.dto.AuditLogDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;

import java.util.function.Consumer;

/**
 * Audit Log Service
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public interface IAuditLogService extends IService<AuditLog> {

    /**
     * Query the whole audit log
     *
     * @param filter  filters
     * @param page    page
     * @param limit   limit
     * @param isAsc   ascending or descending
     * @param orderBy the order by field (time or actor)
     * @return entries
     */
    PageDTO<AuditLogDTO> getAuditLogs(AuditFilter filter, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Query the entries related to a user: actions by the user and actions on the user's account or
     * resources. Other actors are reduced to their role.
     *
     * @param username username
     * @param filter   filters (actor and IP are ignored)
     * @param page     page
     * @param limit    limit
     * @return entries
     */
    PageDTO<AuditLogDTO> getUserAuditLogs(String username, AuditFilter filter, Integer page, Integer limit);

    /**
     * Stream matching entries, newest first
     *
     * @param filter filters
     * @param max    maximum number of entries
     * @param sink   receives each entry
     * @return number of entries
     */
    long export(AuditFilter filter, int max, Consumer<AuditLogDTO> sink);

    /**
     * Count matching entries
     *
     * @param filter filters
     * @return count
     */
    long count(AuditFilter filter);
}
