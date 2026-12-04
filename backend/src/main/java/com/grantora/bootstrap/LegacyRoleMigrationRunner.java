package com.grantora.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Safely and idempotently migrates legacy officer role strings
 * (FIELD_OFFICER, DISTRICT_OFFICER, FINANCE_OFFICER) in the users table to
 * Role.OFFICER paired with the corresponding officer_level (FIELD, DISTRICT, FINANCE).
 * Runs before AdminBootstrapRunner and avoids hydrating User entities via JPA.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LegacyRoleMigrationRunner implements ApplicationRunner {

    private static final Logger logger =
            LoggerFactory.getLogger(LegacyRoleMigrationRunner.class);

    private static final String TABLE_EXISTS_SQL = """
            SELECT COUNT(*)
            FROM information_schema.tables
            WHERE table_schema = DATABASE()
              AND table_name = 'users'
            """;

    private static final String NORMALIZE_LEGACY_OFFICER_ROLES_SQL = """
            UPDATE users
            SET
                officer_level = CASE
                    WHEN UPPER(TRIM(role)) = 'FIELD_OFFICER'
                        THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'FIELD')
                    WHEN UPPER(TRIM(role)) = 'DISTRICT_OFFICER'
                        THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'DISTRICT')
                    WHEN UPPER(TRIM(role)) = 'FINANCE_OFFICER'
                        THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'FINANCE')
                    WHEN UPPER(TRIM(role)) = 'STATE_OFFICER'
                        THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'STATE')
                    ELSE officer_level
                END,
                role = 'OFFICER'
            WHERE UPPER(TRIM(role)) IN ('FIELD_OFFICER', 'DISTRICT_OFFICER', 'FINANCE_OFFICER', 'STATE_OFFICER')
            """;

    private static final String NORMALIZE_STANDARD_ROLE_CASING_SQL = """
            UPDATE users
            SET role = UPPER(TRIM(role))
            WHERE role IS NOT NULL
              AND UPPER(TRIM(role)) IN ('ADMIN', 'BENEFICIARY', 'OFFICER')
              AND role <> UPPER(TRIM(role))
            """;

    private static final String NORMALIZE_OFFICER_LEVEL_CASING_SQL = """
            UPDATE users
            SET officer_level = UPPER(TRIM(officer_level))
            WHERE role = 'OFFICER'
              AND officer_level IS NOT NULL
              AND officer_level <> UPPER(TRIM(officer_level))
            """;

    private final JdbcTemplate jdbcTemplate;

    public LegacyRoleMigrationRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Integer tableCount = jdbcTemplate.queryForObject(TABLE_EXISTS_SQL, Integer.class);
        if (tableCount == null || tableCount == 0) {
            return;
        }

        int migratedOfficers = jdbcTemplate.update(NORMALIZE_LEGACY_OFFICER_ROLES_SQL);
        int normalizedRoles = jdbcTemplate.update(NORMALIZE_STANDARD_ROLE_CASING_SQL);
        int normalizedLevels = jdbcTemplate.update(NORMALIZE_OFFICER_LEVEL_CASING_SQL);

        if (migratedOfficers > 0 || normalizedRoles > 0 || normalizedLevels > 0) {
            logger.info(
                    "Role migration completed safely: {} legacy officer role(s) updated, {} role casing fix(es), {} officer_level casing fix(es).",
                    migratedOfficers,
                    normalizedRoles,
                    normalizedLevels);
        }
    }
}
