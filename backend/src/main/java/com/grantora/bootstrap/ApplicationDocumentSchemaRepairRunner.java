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
 * Safely and idempotently repairs legacy schema leftovers on {@code application_documents}:
 * <ul>
 *   <li>Drops any foreign key on {@code application_documents.application_id} that still
 *       references the legacy {@code applications} table instead of {@code grant_applications}.</li>
 *   <li>Allows NULL/default on the legacy {@code document_name} column so Hibernate inserts
 *       using {@code file_name} succeed cleanly.</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class ApplicationDocumentSchemaRepairRunner implements ApplicationRunner {

    private static final Logger logger =
            LoggerFactory.getLogger(ApplicationDocumentSchemaRepairRunner.class);

    private static final String LEGACY_FK_SQL = """
            SELECT CONSTRAINT_NAME
            FROM information_schema.KEY_COLUMN_USAGE
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'application_documents'
              AND COLUMN_NAME = 'application_id'
              AND REFERENCED_TABLE_NAME = 'applications'
            """;

    private static final String COLUMN_INFO_SQL = """
            SELECT IS_NULLABLE, COLUMN_DEFAULT, DATA_TYPE
            FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'application_documents'
              AND COLUMN_NAME = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public ApplicationDocumentSchemaRepairRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        dropLegacyApplicationsForeignKeys();
        relaxLegacyColumn("document_name", "VARCHAR(200) NULL DEFAULT NULL");
    }

    private void dropLegacyApplicationsForeignKeys() {
        try {
            List<String> legacyConstraints = jdbcTemplate.queryForList(LEGACY_FK_SQL, String.class);
            if (legacyConstraints == null || legacyConstraints.isEmpty()) {
                return;
            }
            for (String constraintName : legacyConstraints) {
                if (constraintName != null && constraintName.matches("^[A-Za-z0-9_]+$")) {
                    jdbcTemplate.execute(
                            "ALTER TABLE application_documents DROP FOREIGN KEY `" + constraintName + "`");
                    logger.info(
                            "Dropped legacy foreign key '{}' on application_documents referencing applications(id).",
                            constraintName);
                }
            }
        } catch (Exception ex) {
            logger.debug("Skipping legacy FK check on application_documents: {}", ex.getMessage());
        }
    }

    private void relaxLegacyColumn(String columnName, String targetDefinition) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(COLUMN_INFO_SQL, columnName);
            if (rows == null || rows.isEmpty()) {
                return;
            }
            Map<String, Object> col = rows.get(0);
            String isNullable = col.get("IS_NULLABLE") == null ? "" : col.get("IS_NULLABLE").toString();
            Object columnDefault = col.get("COLUMN_DEFAULT");
            if ("NO".equalsIgnoreCase(isNullable) && columnDefault == null) {
                jdbcTemplate.execute(
                        "ALTER TABLE application_documents MODIFY COLUMN `" + columnName + "` " + targetDefinition);
                logger.info("Relaxed legacy NOT NULL column application_documents.{}", columnName);
            }
        } catch (Exception ex) {
            logger.debug("Skipping column check for application_documents.{}: {}", columnName, ex.getMessage());
        }
    }
}
