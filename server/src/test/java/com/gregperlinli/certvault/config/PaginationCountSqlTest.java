package com.gregperlinli.certvault.config;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * Regression test: JSqlParser 5.4 rejects {@code uuid} as a column name, so MyBatis-Plus could not
 * optimize pagination count queries and logged a warning on every paged request
 *
 * @author gregPerlinLi
 */
class PaginationCountSqlTest {

    @Test
    void parsesQueriesWithUuidColumn() {
        assertDoesNotThrow(() -> CCJSqlParserUtil.parse(
                "SELECT id,uuid,algorithm,key_size,privkey,cert,ca_uuid,owner,not_before,not_after,created_at,"
                        + "modified_at,comment,deleted FROM `certificate` "
                        + "WHERE (deleted = ? AND (uuid LIKE ? OR comment LIKE ? OR ca_uuid LIKE ?))"));
    }
}
