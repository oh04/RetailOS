ALTER TABLE store_hours ADD COLUMN staff_starts TIME NOT NULL DEFAULT '09:00',
 ADD COLUMN staff_ends TIME NOT NULL DEFAULT '21:00',
 ADD COLUMN staff_closed BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE store_hours SET staff_starts=opens_at,staff_ends=closes_at,staff_closed=closed;
ALTER TABLE store_hours ADD CONSTRAINT staff_window CHECK(staff_ends>staff_starts),
 ADD CONSTRAINT staff_covers_store CHECK(closed OR (NOT staff_closed AND staff_starts<=opens_at AND staff_ends>=closes_at));
