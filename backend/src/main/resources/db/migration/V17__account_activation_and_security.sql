ALTER TABLE app_users ADD COLUMN pending_activation BOOLEAN NOT NULL DEFAULT FALSE,
 ADD COLUMN setup_complete BOOLEAN NOT NULL DEFAULT TRUE,
 ADD COLUMN session_version BIGINT NOT NULL DEFAULT 0,
 ADD COLUMN activation_hash TEXT,
 ADD COLUMN activation_expires_at TIMESTAMPTZ;
CREATE TABLE auth_attempts(bucket TEXT PRIMARY KEY, window_start TIMESTAMPTZ NOT NULL, attempts INTEGER NOT NULL);
CREATE TABLE availability_requests(
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 user_id BIGINT NOT NULL REFERENCES app_users(id),
 desired_hours INTEGER NOT NULL CHECK(desired_hours BETWEEN 0 AND 80),
 status TEXT NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','DENIED','SUPERSEDED')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 reviewed_by BIGINT REFERENCES app_users(id), reviewed_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX one_pending_availability ON availability_requests(user_id) WHERE status='PENDING';
CREATE TABLE requested_availability_windows(
 request_id BIGINT NOT NULL REFERENCES availability_requests(id) ON DELETE CASCADE,
 day_of_week INTEGER NOT NULL CHECK(day_of_week BETWEEN 1 AND 7), starts_at TIME NOT NULL, ends_at TIME NOT NULL,
 CHECK(ends_at>starts_at)
);
