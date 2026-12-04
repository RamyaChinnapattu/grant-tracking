-- Grantora Automated Beneficiary Email Notifications Migration
-- Preserves all existing beneficiary_email_logs rows while enabling WELCOME emails,
-- QUEUED/SENT_TO_SMTP/FAILED status tracking, trigger events, and safe retries.

ALTER TABLE beneficiary_email_logs
    MODIFY COLUMN notification_type VARCHAR(50) NOT NULL,
    MODIFY COLUMN status VARCHAR(30) NOT NULL,
    MODIFY COLUMN beneficiary_id BIGINT NULL;

ALTER TABLE beneficiary_email_logs
    ADD COLUMN IF NOT EXISTS user_id BIGINT NULL,
    ADD COLUMN IF NOT EXISTS trigger_event VARCHAR(100) NULL,
    ADD COLUMN IF NOT EXISTS plain_text_body TEXT NULL,
    ADD COLUMN IF NOT EXISTS html_body LONGTEXT NULL,
    ADD COLUMN IF NOT EXISTS attempt_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_attempt_at DATETIME(6) NULL,
    ADD COLUMN IF NOT EXISTS next_retry_at DATETIME(6) NULL;

UPDATE beneficiary_email_logs SET status = 'QUEUED' WHERE status = 'PENDING';
UPDATE beneficiary_email_logs SET status = 'SENT_TO_SMTP' WHERE status = 'SENT';
