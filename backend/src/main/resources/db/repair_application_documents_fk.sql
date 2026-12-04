-- Safe, idempotent migration script for Grantora application_documents table.
-- Removes any legacy foreign key pointing to the obsolete `applications` table
-- while keeping the active foreign key to `grant_applications(id)`, and ensures
-- legacy `document_name` column does not block JPA inserts into `application_documents`.

-- 1. Drop legacy FK `application_documents_ibfk_1` (referencing `applications`) if present:
--    ALTER TABLE application_documents DROP FOREIGN KEY application_documents_ibfk_1;

-- 2. Make legacy `document_name` nullable if it was created NOT NULL without a default:
--    ALTER TABLE application_documents MODIFY COLUMN document_name VARCHAR(200) NULL DEFAULT NULL;
