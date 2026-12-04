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
 * Safely widens disbursement status and audit action columns from legacy ENUM/short VARCHAR
 * to VARCHAR(40)/VARCHAR(60) without modifying or deleting existing plan records.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class DisbursementSchemaMigrationRunner implements ApplicationRunner {

    private static final Logger logger =
            LoggerFactory.getLogger(DisbursementSchemaMigrationRunner.class);

    private static final String COLUMN_INFO_SQL = """
            SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH
            FROM information_schema.columns
            WHERE table_schema = DATABASE()
              AND table_name = ?
              AND column_name = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public DisbursementSchemaMigrationRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureColumnWidth("disbursement_installments", "status", 40, false);
        ensureColumnWidth("disbursement_plans", "plan_status", 30, false);
        ensureColumnWidth("disbursement_plan_audit", "action", 60, false);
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
}
