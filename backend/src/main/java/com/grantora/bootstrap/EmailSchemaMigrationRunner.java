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
 * Safely migrates beneficiary_email_logs from legacy ENUM columns and non-null beneficiary_id
 * to widened VARCHAR columns supporting WELCOME emails, QUEUED/SENT_TO_SMTP/FAILED states, and retries.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class EmailSchemaMigrationRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(EmailSchemaMigrationRunner.class);

    private static final String COLUMN_INFO_SQL = """
            SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, IS_NULLABLE
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND table_name = ?
              AND column_name = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public EmailSchemaMigrationRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureColumnWidth("beneficiary_email_logs", "notification_type", 50, false);
        ensureColumnWidth("beneficiary_email_logs", "status", 30, false);
        ensureNullableBigInt("beneficiary_email_logs", "beneficiary_id");
        normalizeLegacyStatuses();
    }

    private void ensureColumnWidth(String tableName, String columnName, int minLength, boolean nullable) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(COLUMN_INFO_SQL, tableName, columnName);
            if (rows == null || rows.isEmpty()) {
                return;
            }
            Map<String, Object> col = rows.get(0);
            String dataType = col.get("DATA_TYPE") == null ? "" : col.get("DATA_TYPE").toString();
            Object lengthObj = col.get("CHARACTER_MAXIMUM_LENGTH");
            long length = lengthObj instanceof Number number ? number.longValue() : 0L;

            if ("enum".equalsIgnoreCase(dataType) || length < minLength) {
                String nullClause = nullable ? "NULL" : "NOT NULL";
                jdbcTemplate.execute(
                        "ALTER TABLE `" + tableName + "` MODIFY COLUMN `" + columnName + "` VARCHAR(" + minLength + ") " + nullClause);
                logger.info("Widened {}.{} to VARCHAR({})", tableName, columnName, minLength);
            }
        } catch (Exception ex) {
            logger.debug("Skipping column check for {}.{}: {}", tableName, columnName, ex.getMessage());
        }
    }

    private void ensureNullableBigInt(String tableName, String columnName) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(COLUMN_INFO_SQL, tableName, columnName);
            if (rows == null || rows.isEmpty()) {
                return;
            }
            String isNullable = rows.get(0).get("IS_NULLABLE") == null
                    ? "" : rows.get(0).get("IS_NULLABLE").toString();
            if ("NO".equalsIgnoreCase(isNullable)) {
                jdbcTemplate.execute("ALTER TABLE `" + tableName + "` MODIFY COLUMN `" + columnName + "` BIGINT NULL");
                logger.info("Updated {}.{} to allow NULL for registration welcome emails", tableName, columnName);
            }
        } catch (Exception ex) {
            logger.debug("Skipping nullable check for {}.{}: {}", tableName, columnName, ex.getMessage());
        }
    }

    private void normalizeLegacyStatuses() {
        try {
            int queuedUpdated = jdbcTemplate.update(
                    "UPDATE beneficiary_email_logs SET status = 'QUEUED' WHERE status = 'PENDING'");
            int sentUpdated = jdbcTemplate.update(
                    "UPDATE beneficiary_email_logs SET status = 'SENT_TO_SMTP' WHERE status = 'SENT'");
            if (queuedUpdated > 0 || sentUpdated > 0) {
                logger.info("Normalized legacy email statuses: PENDING->QUEUED ({}), SENT->SENT_TO_SMTP ({})",
                        queuedUpdated, sentUpdated);
            }
        } catch (Exception ex) {
            logger.debug("Skipping legacy email status normalization: {}", ex.getMessage());
        }
    }
}
