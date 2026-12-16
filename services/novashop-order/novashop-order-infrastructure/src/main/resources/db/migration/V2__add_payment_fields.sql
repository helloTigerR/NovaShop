ALTER TABLE orders ADD COLUMN payment_id varchar(32);
ALTER TABLE orders ADD COLUMN paid_at timestamptz;
