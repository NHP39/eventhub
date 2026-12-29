ALTER TABLE event_cancellation_requests DROP CONSTRAINT IF EXISTS event_cancellation_requests_status_check;
ALTER TABLE event_cancellation_requests ADD CONSTRAINT event_cancellation_requests_status_check
    CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED','REFUND_PENDING','REFUND_COMPLETED'));
