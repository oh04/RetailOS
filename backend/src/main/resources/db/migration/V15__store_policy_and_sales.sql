CREATE TABLE store_policy (
 id INTEGER PRIMARY KEY CHECK(id=1),
 default_weekly_hours INTEGER NOT NULL DEFAULT 320 CHECK(default_weekly_hours BETWEEN 0 AND 10000),
 slow_sales_days INTEGER NOT NULL DEFAULT 30 CHECK(slow_sales_days BETWEEN 1 AND 3650)
);
INSERT INTO store_policy(id) VALUES(1);
ALTER TABLE products ADD COLUMN sales_tracking_since TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 ADD COLUMN last_sold_at TIMESTAMPTZ;
CREATE INDEX products_last_sold ON products(last_sold_at);
