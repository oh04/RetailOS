ALTER TABLE time_entries ADD COLUMN entry_source TEXT NOT NULL DEFAULT 'CLOCK' CHECK(entry_source IN ('CLOCK','CORRECTION','CALL_IN'));
CREATE TABLE punch_corrections (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 user_id BIGINT NOT NULL REFERENCES app_users(id),
 time_entry_id BIGINT REFERENCES time_entries(id),
 shift_id BIGINT,
 original_in TIMESTAMPTZ, original_out TIMESTAMPTZ,
 proposed_in TIMESTAMPTZ NOT NULL, proposed_out TIMESTAMPTZ NOT NULL CHECK(proposed_out>proposed_in),
 reason TEXT NOT NULL,
 status TEXT NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','DENIED','CANCELLED')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 reviewed_by BIGINT REFERENCES app_users(id), reviewed_at TIMESTAMPTZ, review_note TEXT NOT NULL DEFAULT ''
);
CREATE UNIQUE INDEX one_pending_punch_correction ON punch_corrections(time_entry_id) WHERE status='PENDING' AND time_entry_id IS NOT NULL;
CREATE TABLE clock_in_overrides (
 id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 user_id BIGINT NOT NULL REFERENCES app_users(id),
 department_id BIGINT NOT NULL REFERENCES departments(id),
 shift_id BIGINT,
 expected_end TIMESTAMPTZ NOT NULL,
 expires_at TIMESTAMPTZ NOT NULL,
 reason TEXT NOT NULL,
 approved_by BIGINT NOT NULL REFERENCES app_users(id),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 consumed_at TIMESTAMPTZ, revoked_at TIMESTAMPTZ
);
CREATE INDEX clock_override_user ON clock_in_overrides(user_id,expires_at);
