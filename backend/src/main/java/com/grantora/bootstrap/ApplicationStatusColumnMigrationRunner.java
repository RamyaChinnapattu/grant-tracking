package com.grantora.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Safely widens existing MySQL application status columns if they were created
 * with length < 40 (e.g., VARCHAR(20)), ensuring statuses such as
 * READY_FOR_VERIFICATION persist without truncation errors.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ApplicationStatusColumnMigrationRunner implements ApplicationRunner {

    private static final Logger logger =
            LoggerFactory.getLogger(ApplicationStatusColumnMigrationRunner.class);

    private static final String COLUMN_INFO_SQL = """
            SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND table_name = ?
              AND column_name = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public ApplicationStatusColumnMigrationRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureColumnWidth("grant_applications", "status", false);
        ensureColumnWidth("grant_application_status_history", "from_status", true);
        ensureColumnWidth("grant_application_status_history", "to_status", false);
        ensureColumnWidth("application_verification_history", "previous_status", true);
        ensureColumnWidth("application_verification_history", "new_status", true);
    }

    private void ensureColumnWidth(String tableName, String columnName, boolean nullable) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(COLUMN_INFO_SQL, tableName, columnName);
            if (rows == null || rows.isEmpty()) {
                return;
            }
            Map<String, Object> column = rows.get(0);
            String dataType = column.get("DATA_TYPE") == null ? "" : column.get("DATA_TYPE").toString();
            Object lengthObj = column.get("CHARACTER_MAXIMUM_LENGTH");
            long length = lengthObj instanceof Number number ? number.longValue() : 0L;

            if ("enum".equalsIgnoreCase(dataType) || length < 40L) {
                String nullClause = nullable ? "NULL" : "NOT NULL";
                String alterSql = "ALTER TABLE " + tableName + " MODIFY COLUMN " + columnName + " VARCHAR(40) " + nullClause;
                jdbcTemplate.execute(alterSql);
                logger.info("Widened {}.{} column to VARCHAR(40) ({})", tableName, columnName, nullClause);
            }
        } catch (Exception ex) {
            logger.debug("Skipping column width check for {}.{}: {}", tableName, columnName, ex.getMessage());
        }
    }
}
