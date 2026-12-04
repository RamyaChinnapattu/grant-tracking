

START TRANSACTION;

UPDATE users
SET
    officer_level = CASE
        WHEN UPPER(TRIM(role)) = 'FIELD_OFFICER'
            THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'FIELD')
        WHEN UPPER(TRIM(role)) = 'DISTRICT_OFFICER'
            THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'DISTRICT')
        WHEN UPPER(TRIM(role)) = 'FINANCE_OFFICER'
            THEN COALESCE(NULLIF(UPPER(TRIM(officer_level)), ''), 'FINANCE')
        ELSE officer_level
    END,
    role = 'OFFICER'
WHERE UPPER(TRIM(role)) IN ('FIELD_OFFICER', 'DISTRICT_OFFICER', 'FINANCE_OFFICER');

UPDATE users
SET role = UPPER(TRIM(role))
WHERE role IS NOT NULL
  AND UPPER(TRIM(role)) IN ('ADMIN', 'BENEFICIARY', 'OFFICER')
  AND role <> UPPER(TRIM(role));

UPDATE users
SET officer_level = UPPER(TRIM(officer_level))
WHERE role = 'OFFICER'
  AND officer_level IS NOT NULL
  AND officer_level <> UPPER(TRIM(officer_level));

COMMIT;
