package com.gregperlinli.certvault.utils;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.gregperlinli.certvault.domain.entities.User;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Locale;

/**
 * Shared helpers for list queries (search, filter and sort)
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code QueryUtils}
 * @date 2026/12/9
 */
public class QueryUtils {

    /**
     * Certificates expiring within this many days are reported as "expiring"
     */
    public static final int EXPIRING_DAYS = 30;

    /**
     * The expiry runway of the dashboard: expiring within 90 days, or expired in the last 30
     */
    private static final int DUE_DAYS = 90;
    private static final int DUE_PAST_DAYS = 30;

    private QueryUtils() {
    }

    /**
     * Get the (quoted) table name of an entity
     *
     * @param entity entity class
     * @return table name as used in SQL
     */
    public static String table(Class<?> entity) {
        return TableInfoHelper.getTableInfo(entity).getTableName();
    }

    /**
     * SQL expression resolving the username of a user id column, usable in ORDER BY
     *
     * @param entity    entity holding the user id column
     * @param uidColumn user id column
     * @return SQL expression
     */
    public static String usernameOf(Class<?> entity, String uidColumn) {
        return "(SELECT username FROM " + table(User.class) + " WHERE id = " + table(entity) + "." + uidColumn + ")";
    }

    /**
     * Whether a keyword is present
     *
     * @param keyword keyword
     * @return true if not blank
     */
    public static boolean hasText(String keyword) {
        return keyword != null && !keyword.isBlank();
    }

    /**
     * Apply a certificate validity filter based on not_before / not_after
     *
     * @param wrapper query wrapper
     * @param status  pending, expired, expiring, active or due
     */
    public static <T> void validity(QueryWrapper<T> wrapper, String status) {
        if ( !hasText(status) ) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime soon = now.plusDays(EXPIRING_DAYS);
        switch (status) {
            case "pending" -> wrapper.gt("not_before", now);
            case "expired" -> wrapper.lt("not_after", now);
            case "expiring" -> wrapper.le("not_before", now).ge("not_after", now).lt("not_after", soon);
            case "active" -> wrapper.le("not_before", now).ge("not_after", soon);
            case "due" -> wrapper.le("not_before", now)
                    .ge("not_after", now.minusDays(DUE_PAST_DAYS)).lt("not_after", now.plusDays(DUE_DAYS + 1));
            default -> {
            }
        }
    }

    /**
     * Apply keyword search, role filter and sorting to a user query
     *
     * @param wrapper user query wrapper
     * @param keyword matches username, display name or email
     * @param role    role filter, null for all
     * @param isAsc   ascending or descending
     * @param orderBy username, displayName, email or role
     */
    public static void users(QueryWrapper<User> wrapper, String keyword, Integer role, Boolean isAsc, String orderBy) {
        wrapper.eq("deleted", false);
        search(wrapper, keyword, null, null, "username", "display_name", "email");
        if ( role != null ) {
            wrapper.eq("role", role);
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "username" -> wrapper.orderBy(true, asc, "username");
                case "displayName" -> wrapper.orderBy(true, asc, "display_name");
                case "email" -> wrapper.orderBy(true, asc, "email");
                case "role" -> wrapper.orderBy(true, asc, "role");
                default -> {
                }
            }
        }
        wrapper.orderByAsc("username");
    }

    /**
     * Match a keyword against several columns, and optionally a set of owner ids. Ignores upper and lower case on
     * every database: LIKE alone does so only on MySQL.
     *
     * @param wrapper     query wrapper
     * @param keyword     keyword
     * @param ownerColumn owner id column, null to skip
     * @param ownerIds    ids of users matching the keyword
     * @param columns     columns to match with LIKE
     */
    public static <T> void search(QueryWrapper<T> wrapper, String keyword, String ownerColumn,
                                  Collection<Integer> ownerIds, String... columns) {
        if ( !hasText(keyword) ) {
            return;
        }
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        wrapper.and(w -> {
            for ( int i = 0; i < columns.length; i++ ) {
                if ( i > 0 ) {
                    w.or();
                }
                w.like("LOWER(" + columns[i] + ")", kw);
            }
            if ( ownerColumn != null && ownerIds != null && !ownerIds.isEmpty() ) {
                w.or().in(ownerColumn, ownerIds);
            }
        });
    }

}
