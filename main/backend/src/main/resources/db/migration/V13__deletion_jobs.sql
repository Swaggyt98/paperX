CREATE TABLE deletion_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    target_type VARCHAR(20) NOT NULL,
    target_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_by BIGINT NOT NULL,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP NULL,
    CONSTRAINT fk_deletion_jobs_user FOREIGN KEY (requested_by) REFERENCES users(id)
);

CREATE TABLE deletion_checks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    component VARCHAR(20) NOT NULL,
    target_key VARCHAR(500) NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    checked_at TIMESTAMP NULL,
    error_message VARCHAR(1000) NULL,
    CONSTRAINT fk_deletion_checks_job FOREIGN KEY (job_id) REFERENCES deletion_jobs(id) ON DELETE CASCADE,
    INDEX idx_deletion_checks_job (job_id)
);
