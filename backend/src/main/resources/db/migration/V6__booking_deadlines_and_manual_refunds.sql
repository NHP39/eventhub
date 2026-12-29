ALTER TABLE bookings ADD COLUMN expires_at timestamp;
ALTER TABLE bookings ADD COLUMN zalopay_payment_url text;
UPDATE bookings AS b SET expires_at = least(b.booking_date + interval '15 minutes', e.start_time)
FROM events AS e WHERE b.event_id = e.id AND b.status = 'PENDING';
CREATE INDEX bookings_pending_expiry_idx ON bookings(expires_at) WHERE status = 'PENDING';

ALTER TABLE payments DROP CONSTRAINT IF EXISTS payments_status_check;
ALTER TABLE payments ADD CONSTRAINT payments_status_check CHECK (status IN ('PENDING','SUCCESS','FAILED','REFUND_PENDING','REFUNDED'));
ALTER TABLE payments ADD COLUMN refund_at timestamp;
ALTER TABLE payments ADD COLUMN refund_by_id bigint REFERENCES users(id);
ALTER TABLE payments ADD COLUMN refund_evidence varchar(1000);
ALTER TABLE payments ADD COLUMN refund_simulated boolean;

ALTER TABLE event_cancellation_requests DROP CONSTRAINT IF EXISTS event_cancellation_requests_status_check;
ALTER TABLE event_cancellation_requests ADD CONSTRAINT event_cancellation_requests_status_check
    CHECK (status IN ('PENDING','APPROVED','REJECTED','REFUND_PENDING','REFUND_COMPLETED'));
