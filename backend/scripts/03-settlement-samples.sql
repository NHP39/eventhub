-- EventHub V8, bộ minh họa EH-QT-261230. Chạy trọn tệp trong một phiên riêng.
-- Chỉ thêm dữ liệu. Không gọi cổng thanh toán, gửi thư hoặc chuyển tiền.
-- Mặc định chỉ chạy thử, không tự động cài qua Flyway.
BEGIN;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '25s';
SET LOCAL search_path = pg_catalog, public;
SET LOCAL TIME ZONE 'Asia/Ho_Chi_Minh';
LOCK TABLE events, ticket_categories, bookings, booking_details, payments, event_settlements
    IN SHARE ROW EXCLUSIVE MODE;
DO $seed$
DECLARE
    tag constant text := 'EH-QT-261230';
    sample_note constant text := '[EH-QT-261230] Dữ liệu minh họa quyết toán, không phát sinh giao dịch thật.';
    item record;
    event_key bigint;
    category_key bigint;
    order_key bigint;
    request_key bigint;
    order_code text;
    tx text;
    receipt_code text;
    starts timestamp;
    paid timestamp;
    submitted timestamp;
    principal numeric(14,2);
    fees numeric(14,2);
    cut numeric(14,2);
    net numeric(14,2);
    statement_text text;
    changes jsonb;
    tokens text;
BEGIN
    IF EXISTS (SELECT 1 FROM events WHERE description LIKE '['||tag||']%')
       OR EXISTS (SELECT 1 FROM bookings WHERE booking_code LIKE tag||'-%')
       OR EXISTS (SELECT 1 FROM payments WHERE transaction_id LIKE tag||'-%')
       OR EXISTS (SELECT 1 FROM event_settlements WHERE note LIKE '['||tag||']%') THEN
        RAISE EXCEPTION 'Sample batch already present';
    END IF;
    IF (SELECT count(*) FROM users WHERE (id,role) IN ((1,'USER'),(2,'USER'),(5,'USER'),(3,'MANAGER'),(4,'ADMIN'))
            AND email LIKE '%test%' AND is_active)<>5
       OR NOT EXISTS (SELECT 1 FROM events WHERE id=5 AND venue_id=7 AND manager_id=3 AND category='WORKSHOP')
       OR NOT EXISTS (SELECT 1 FROM zones WHERE id=17 AND venue_id=7 AND is_active AND capacity>=20)
       OR (SELECT config_value::numeric FROM system_configs WHERE config_key='COMMISSION_RATE') IS DISTINCT FROM 5
       OR (SELECT config_value::numeric FROM system_configs WHERE config_key='SERVICE_FEE') IS DISTINCT FROM 10000 THEN
        RAISE EXCEPTION 'Account, venue or fee configuration changed';
    END IF;
    FOR item IN SELECT * FROM (VALUES
        (1, 'Workshop nến thơm – Hương gỗ mùa đông', DATE '2026-12-20', 250000, 2, 1, 'PAID'),
        (2, 'Workshop nến thơm – Sắc hương Giáng sinh', DATE '2026-12-23', 200000, 3, 2, 'PENDING'),
        (3, 'Workshop nến thơm – Vườn hương cuối năm', DATE '2026-12-26', 180000, 2, 5, 'UNSUBMITTED')
    ) AS v(n,title,day_of_event,price,qty,buyer,stage) LOOP
        starts := item.day_of_event + time '14:00';
        paid := starts - interval '3 days 4 hours';
        submitted := starts + interval '4 hours';
        IF starts + interval '2 days' >= localtimestamp OR EXISTS (
            SELECT 1 FROM events WHERE (venue_id=7 AND start_time<starts+interval '2 hours' AND end_time>starts)
               OR title=item.title
        ) THEN RAISE EXCEPTION 'Date or event conflict'; END IF;
        principal := item.price * item.qty;
        fees := 10000 * item.qty;
        cut := round(principal*0.05,0);
        net := principal-cut;
        order_code := tag||'-B'||item.n;
        tx := tag||'-TX'||item.n;
        SELECT string_agg(gen_random_uuid()::text, ',') INTO tokens FROM generate_series(1,item.qty);
        INSERT INTO events(title,category,venue_id,manager_id,organizer_name,event_address,
            description,short_description,thumbnail_url,banner_url,image_url,start_time,end_time,
            sale_start_time,sale_end_time,status,is_featured,created_at,updated_at)
        SELECT item.title,category,venue_id,manager_id,organizer_name,event_address,
            sample_note||' Người tham dự tự phối hương và hoàn thiện nến thơm.',
            'Thực hành phối hương và làm nến tại The Chill Aroma.',thumbnail_url,banner_url,image_url,
            starts,starts+interval '2 hours',starts-interval '12 days',starts-interval '30 minutes',
            'COMPLETED',false,starts-interval '14 days',starts+interval '2 hours'
        FROM events WHERE id=5 RETURNING id INTO event_key;
        INSERT INTO ticket_categories(event_id,zone_id,name,price,total_quantity,sold_quantity,
            remaining_quantity,max_per_booking,status,created_at,updated_at)
        VALUES(event_key,17,'Vé tham dự',item.price,20,item.qty,20-item.qty,5,'CLOSED',starts-interval '14 days',starts)
        RETURNING id INTO category_key;
        INSERT INTO bookings(booking_code,user_id,event_id,booking_date,event_date,total_tickets,
            total_amount,ticket_amount,service_fee_amount,commission_rate,commission_amount,
            is_checked_in,qr_secret_token,checked_in_ticket_tokens,status,note,created_at,updated_at)
        VALUES(order_code,item.buyer,event_key,paid-interval '2 minutes',item.day_of_event,item.qty,
            principal+fees,principal,fees,5,cut,true,tokens,tokens,'CONFIRMED',sample_note,
            paid-interval '2 minutes',starts) RETURNING id INTO order_key;
        INSERT INTO booking_details(booking_id,ticket_category_id,quantity,unit_price,subtotal,created_at,updated_at)
        VALUES(order_key,category_key,item.qty,item.price,principal,paid-interval '2 minutes',paid);
        INSERT INTO payments(booking_id,amount,payment_date,payment_method,status,transaction_id,note,created_at,updated_at)
        VALUES(order_key,principal+fees,paid,'ZALOPAY','SUCCESS',tx,sample_note,paid,paid);

        IF item.stage='UNSUBMITTED' THEN CONTINUE; END IF;
        -- Giữ thứ tự thuộc tính, tỷ lệ và độ chính xác như EventFinanceService.Line.
        statement_text := format('[{"bookingId":%s,"bookingCode":"%s","tickets":%s,"transactionId":"%s","paidAt":"%s","gross":%s,"ticketAmount":%s,"fees":%s,"rate":5,"commission":%s,"organizer":%s,"state":"SUCCESS","needsReview":false}]',
            order_key,order_code,item.qty,tx,to_char(paid,'YYYY-MM-DD"T"HH24:MI:SS'),
            (principal+fees)::numeric(14,2),principal,fees,cut,net);
        changes := jsonb_build_array(jsonb_build_object('actorId',3,'at',submitted,'from',NULL,
            'to','PENDING','amount',net,'reason',sample_note,'reference',NULL));
        INSERT INTO event_settlements(event_id,manager_id,status,amount,statement,history,created_at,note)
        VALUES(event_key,3,'PENDING',net,statement_text,changes::text,submitted,sample_note)
        RETURNING id INTO request_key;
        IF item.stage='PAID' THEN
            receipt_code := 'EH-SIM-'||request_key;
            changes := changes || jsonb_build_array(
                jsonb_build_object('actorId',4,'at',submitted+interval '1 day','from','PENDING','to','APPROVED',
                    'amount',net,'reason',sample_note,'reference','QT-'||request_key),
                jsonb_build_object('actorId',4,'at',submitted+interval '2 days','from','APPROVED','to','PAID',
                    'amount',net,'reason',sample_note,'reference',receipt_code));
            UPDATE event_settlements SET status='PAID',history=changes::text,receipt=receipt_code,
                paid_at=submitted+interval '2 days' WHERE id=request_key AND event_id=event_key;
        END IF;
    END LOOP;
    IF (SELECT count(*) FROM bookings WHERE note=sample_note)<>3
       OR (SELECT sum(amount) FROM payments WHERE note=sample_note) IS DISTINCT FROM 1530000
       OR (SELECT sum(amount) FROM event_settlements WHERE note=sample_note AND status='PAID') IS DISTINCT FROM 475000
       OR (SELECT sum(amount) FROM event_settlements WHERE note=sample_note AND status='PENDING') IS DISTINCT FROM 570000 THEN
        RAISE EXCEPTION 'Unexpected sample totals';
    END IF;
END
$seed$;
SELECT e.id AS event_id,b.id AS booking_id,p.id AS payment_id,s.id AS request_id,
       coalesce(s.status,'UNSUBMITTED') AS settlement,b.ticket_amount-b.commission_amount AS organizer
FROM events e JOIN bookings b ON b.event_id=e.id JOIN payments p ON p.booking_id=b.id
LEFT JOIN event_settlements s ON s.event_id=e.id
WHERE b.booking_code LIKE 'EH-QT-261230-%' ORDER BY e.id;
ROLLBACK;
