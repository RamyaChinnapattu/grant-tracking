-- Safe, idempotent reference schema migration for Grantora Geographical Master Data.
-- Hibernate ddl-auto=update and GeoMasterBootstrapRunner also apply these safely at startup.

CREATE TABLE IF NOT EXISTS states (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(10) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL UNIQUE,
    normalized_name VARCHAR(120) NOT NULL UNIQUE,
    type VARCHAR(20) NOT NULL DEFAULT 'STATE',
    lgd_code VARCHAR(20) NULL,
    aliases TEXT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
);

CREATE TABLE IF NOT EXISTS districts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    state_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    normalized_name VARCHAR(150) NOT NULL,
    code VARCHAR(30) NOT NULL UNIQUE,
    lgd_code VARCHAR(20) NULL,
    aliases TEXT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_district_state_name UNIQUE (state_id, normalized_name),
    CONSTRAINT fk_districts_state FOREIGN KEY (state_id) REFERENCES states(id)
);

CREATE TABLE IF NOT EXISTS district_officer_assignments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    district_id BIGINT NOT NULL,
    officer_id BIGINT NOT NULL,
    officer_level VARCHAR(20) NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    assigned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    assigned_by_id BIGINT NULL,
    CONSTRAINT uk_district_officer_level UNIQUE (district_id, officer_id, officer_level),
    CONSTRAINT fk_doa_district FOREIGN KEY (district_id) REFERENCES districts(id),
    CONSTRAINT fk_doa_officer FOREIGN KEY (officer_id) REFERENCES users(id),
    CONSTRAINT fk_doa_assigned_by FOREIGN KEY (assigned_by_id) REFERENCES users(id)
);
