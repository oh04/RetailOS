ALTER TABLE time_entries ADD COLUMN scheduled_shift_id BIGINT,
 ADD COLUMN scheduled_start TIMESTAMPTZ,
 ADD COLUMN scheduled_end TIMESTAMPTZ,
 ADD COLUMN scheduled_department TEXT,
 ADD COLUMN clock_out_by BIGINT REFERENCES app_users(id),
 ADD CONSTRAINT attendance_snapshot CHECK (
   (scheduled_shift_id IS NULL AND scheduled_start IS NULL AND scheduled_end IS NULL)
   OR (scheduled_shift_id IS NOT NULL AND scheduled_start IS NOT NULL AND scheduled_end IS NOT NULL AND scheduled_end>scheduled_start)
 );
-- Historical identifiers intentionally survive shift deletion. Old punches remain unlinked.
CREATE INDEX time_entries_scheduled_shift ON time_entries(user_id,scheduled_shift_id);
