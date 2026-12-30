-- EventHub PostgreSQL V8. CHỈ CHẠY THỬ TRÊN BẢN SAO, trong phiên riêng.
-- Chạy toàn bộ tệp. Có DELETE/UPDATE trong giao dịch, kết thúc bằng ROLLBACK.
-- Không đặt trong Flyway. Không có lệnh COMMIT. Không chạy trên Render.
-- Đối chiếu 01-preview-group-cleanup.sql trước. Nếu dữ liệu thay đổi, rà soát lại danh sách.
BEGIN;
SET LOCAL search_path = pg_catalog, public;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '30s';
LOCK TABLE events, ticket_categories, bookings, booking_details, payments, event_settlements,
           search_history, favorite_events, tickets, event_cancellation_requests, system_configs
IN SHARE ROW EXCLUSIVE MODE;

DO $cleanup$
DECLARE
    demos constant bigint[] := ARRAY[101,104,105,106,107];
    demo_orders constant bigint[] := ARRAY[48,56,57,58,60,61,64,65];
    legacy constant bigint[] := ARRAY[1,2,3,12,13,31,32,34,35,36,37,38,39,40,41,42,43,44,45,46,47,49,50,51,52,53,54,55,59,62,63];
    changed integer;
BEGIN
    IF (SELECT config_value::numeric FROM system_configs WHERE config_key='COMMISSION_RATE') IS DISTINCT FROM 5
       OR (SELECT count(*) FROM events)<>23 OR (SELECT count(*) FROM bookings)<>40
       OR (SELECT count(*) FROM payments)<>18 OR (SELECT count(*) FROM booking_details)<>40 THEN
        RAISE EXCEPTION 'Snapshot or rate changed. Review the preview again.';
    END IF;

    IF (SELECT count(*) FROM events e JOIN (VALUES
        (101,'Workshop làm nến thơm tại The Chill Aroma – suất demo 30/12','COMPLETED'),
        (104,'QA EventHub 56 - bản nháp thử nghiệm','DRAFT'),
        (105,'DEMO QR 2912 – Kiểm thử nội bộ, không tham dự','COMPLETED'),
        (106,'DEMO QT 3012 – Kiểm thử nội bộ, không tham dự','COMPLETED'),
        (107,'DEMO QT 3012B – Kiểm thử nội bộ, không tham dự','COMPLETED')
    ) x(id,title,status) ON (e.id,e.title,e.status)=(x.id,x.title,x.status)
    WHERE e.manager_id=3 AND e.venue_id=7)<>5 THEN
        RAISE EXCEPTION 'Demo event identity changed';
    END IF;

    IF EXISTS (SELECT 1 FROM tickets WHERE event_id=ANY(demos))
       OR EXISTS (SELECT 1 FROM favorite_events WHERE event_id=ANY(demos))
       OR EXISTS (SELECT 1 FROM event_cancellation_requests WHERE event_id=ANY(demos))
       OR (SELECT count(*) FROM search_history WHERE id IN (81,83,84,85) AND keyword='demo qr')<>4
       OR (SELECT count(*) FROM ticket_categories WHERE event_id=ANY(demos))<>5
       OR (SELECT count(*) FROM ticket_categories WHERE zone_id=17 AND (id,event_id) IN
           ((101,101),(103,104),(104,105),(105,106),(106,107)))<>5 THEN
        RAISE EXCEPTION 'Unexpected linked data or missing test rows';
    END IF;

    IF (SELECT count(*) FROM bookings WHERE event_id=ANY(demos))<>8
       OR (SELECT count(*) FROM bookings WHERE (id,event_id,status,total_amount) IN
          ((48,101,'EXPIRED',260000),(56,101,'CONFIRMED',260000),(57,101,'CANCELLED',260000),
           (58,101,'EXPIRED',260000),(60,101,'CONFIRMED',520000),(61,105,'CONFIRMED',40000),
           (64,106,'EXPIRED',40000),(65,107,'CONFIRMED',40000)))<>8
       OR (SELECT count(*) FROM booking_details WHERE booking_id=ANY(demo_orders))<>8
       OR (SELECT count(*) FROM booking_details d JOIN bookings b ON b.id=d.booking_id
           JOIN ticket_categories t ON t.id=d.ticket_category_id
           WHERE b.id=ANY(demo_orders) AND d.id=b.id AND t.event_id=b.event_id)<>8
       OR (SELECT count(*) FROM payments WHERE booking_id=ANY(demo_orders))<>4
       OR (SELECT count(*) FROM payments WHERE status='SUCCESS' AND (id,booking_id,amount) IN
           ((54,56,260000),(56,60,520000),(57,61,40000),(59,65,40000)))<>4 THEN
        RAISE EXCEPTION 'Test orders or payments changed';
    END IF;

    -- Không xóa bất kỳ yêu cầu quyết toán nào khác, kể cả khi cùng sự kiện.
    IF (SELECT count(*) FROM event_settlements)<>2 OR
       (SELECT count(*) FROM event_settlements WHERE event_id=107 AND manager_id=3 AND amount=19000
        AND ((id=1 AND status='REJECTED' AND previous_id IS NULL)
          OR (id=2 AND status='PAID' AND previous_id=1 AND receipt IS NOT NULL)))<>2 THEN
        RAISE EXCEPTION 'Settlement history changed';
    END IF;

    -- Giá từng vé lấy từ đơn gốc. Không áp phí dịch vụ hiện tại cho đơn cũ.
    WITH detail AS (
        SELECT d.booking_id, sum(d.subtotal) AS tickets, sum(d.quantity) AS qty,
               bool_and(d.quantity>0 AND d.unit_price>=0 AND d.subtotal=d.unit_price*d.quantity
                        AND t.event_id=b.event_id) AS valid
        FROM booking_details d JOIN ticket_categories t ON t.id=d.ticket_category_id
        JOIN bookings b ON b.id=d.booking_id GROUP BY d.booking_id
    )
    UPDATE bookings b SET ticket_amount=d.tickets, service_fee_amount=b.total_amount-d.tickets,
        commission_rate=5, commission_amount=round(d.tickets*0.05,0)
    FROM detail d
    WHERE b.id=d.booking_id AND b.id=ANY(legacy) AND b.event_id<>ALL(demos)
      AND b.status IN ('CONFIRMED','CANCELLED','EXPIRED')
      AND d.valid AND d.qty=b.total_tickets AND d.tickets<=b.total_amount
      AND num_nonnulls(b.ticket_amount,b.service_fee_amount,b.commission_rate,b.commission_amount)=0;
    GET DIAGNOSTICS changed = ROW_COUNT;
    IF changed<>cardinality(legacy) THEN
        RAISE EXCEPTION 'Expected 31 valid empty splits, got %',changed;
    END IF;

    DELETE FROM event_settlements WHERE event_id=107 AND id=2;
    DELETE FROM event_settlements WHERE event_id=107 AND id=1;
    DELETE FROM payments WHERE booking_id=ANY(demo_orders) AND id IN (54,56,57,59);
    DELETE FROM booking_details WHERE booking_id=ANY(demo_orders);
    DELETE FROM bookings WHERE id=ANY(demo_orders) AND event_id=ANY(demos);
    DELETE FROM ticket_categories WHERE event_id=ANY(demos) AND id IN (101,103,104,105,106);
    DELETE FROM events WHERE id=ANY(demos);
    DELETE FROM search_history WHERE id IN (81,83,84,85) AND keyword='demo qr';

    IF (SELECT count(*) FROM events)<>18 OR (SELECT count(*) FROM ticket_categories)<>18
       OR (SELECT count(*) FROM bookings)<>32 OR (SELECT count(*) FROM payments)<>14
       OR (SELECT count(*) FROM booking_details)<>32 OR EXISTS (SELECT 1 FROM event_settlements)
       OR EXISTS (SELECT 1 FROM bookings WHERE num_nulls(ticket_amount,service_fee_amount,commission_rate,commission_amount)>0)
       OR EXISTS (SELECT 1 FROM search_history WHERE id IN (81,83,84,85))
       OR EXISTS (SELECT 1 FROM ticket_categories t WHERE t.sold_quantity IS DISTINCT FROM
          (SELECT coalesce(sum(d.quantity),0) FROM booking_details d JOIN bookings b ON b.id=d.booking_id
           WHERE d.ticket_category_id=t.id AND b.status='CONFIRMED')) THEN
        RAISE EXCEPTION 'Row counts, ticket inventory or split check failed';
    END IF;
    IF NOT (SELECT count(*)=13 AND sum(p.amount)=2270000 AND sum(b.ticket_amount)=2170000
            AND sum(b.service_fee_amount)=100000 AND sum(b.commission_amount)=108500
            AND sum(b.ticket_amount-b.commission_amount)=2061500
            FROM bookings b JOIN payments p ON p.booking_id=b.id
            WHERE b.status='CONFIRMED' AND p.status='SUCCESS' AND p.amount=b.total_amount
              AND p.transaction_id IS NOT NULL AND p.payment_date IS NOT NULL) THEN
        RAISE EXCEPTION 'Unexpected financial totals';
    END IF;
END
$cleanup$;

SELECT (SELECT count(*) FROM events) AS events, (SELECT count(*) FROM bookings) AS bookings,
       (SELECT count(*) FROM payments) AS payments, (SELECT count(*) FROM search_history) AS searches;
SELECT b.event_id, sum(p.amount) AS gross, sum(b.service_fee_amount+b.commission_amount) AS platform,
       sum(b.ticket_amount-b.commission_amount) AS organizer
FROM bookings b JOIN payments p ON p.booking_id=b.id
WHERE b.status='CONFIRMED' AND p.status='SUCCESS'
GROUP BY ROLLUP(b.event_id) ORDER BY b.event_id NULLS LAST;
ROLLBACK;
