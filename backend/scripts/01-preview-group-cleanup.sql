-- EventHub V8. Xem trước bằng một phiên riêng. Chỉ SELECT, không sửa dữ liệu.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog, public;

-- 1. Không dùng mô tả để lọc vì các sự kiện chính cũng có thông báo demo.
SELECT e.id, e.title, e.status,
       (SELECT count(*) FROM ticket_categories t WHERE t.event_id=e.id) AS ticket_categories,
       (SELECT count(*) FROM bookings b WHERE b.event_id=e.id) AS orders,
       (SELECT sum(p.amount) FROM bookings b JOIN payments p ON p.booking_id=b.id
         WHERE b.event_id=e.id AND p.status='SUCCESS') AS received,
       (SELECT count(*) FROM event_settlements s WHERE s.event_id=e.id) AS settlement_requests
FROM events e WHERE e.id IN (101,104,105,106,107) ORDER BY e.id;

SELECT id, keyword FROM search_history
WHERE id IN (81,83,84,85) AND keyword='demo qr' ORDER BY id;

-- 2. Chỉ đề xuất khi cả bốn trường đều trống và chi tiết vé khớp đơn.
WITH detail AS (
    SELECT d.booking_id, sum(d.subtotal) AS tickets, sum(d.quantity) AS qty,
           bool_and(d.quantity>0 AND d.unit_price>=0 AND d.subtotal=d.unit_price*d.quantity
                    AND t.event_id=b.event_id) AS valid
    FROM booking_details d JOIN ticket_categories t ON t.id=d.ticket_category_id
    JOIN bookings b ON b.id=d.booking_id GROUP BY d.booking_id
)
SELECT b.id, b.event_id, b.status, b.total_amount, d.tickets AS ticket_amount,
       b.total_amount-d.tickets AS service_fee_amount, 5 AS commission_rate,
       round(d.tickets*0.05,0) AS commission_amount,
       CASE WHEN d.valid AND d.qty=b.total_tickets AND d.tickets<=b.total_amount
                 AND num_nonnulls(b.ticket_amount,b.service_fee_amount,b.commission_rate,b.commission_amount)=0
                 AND NOT EXISTS (SELECT 1 FROM event_settlements s WHERE s.event_id=b.event_id)
            THEN 'CANDIDATE' ELSE 'CHECK' END AS review
FROM bookings b LEFT JOIN detail d ON d.booking_id=b.id
WHERE b.id IN (1,2,3,12,13,31,32,34,35,36,37,38,39,40,41,42,43,44,45,46,47,49,50,51,52,53,54,55,59,62,63)
ORDER BY b.id;

-- 3. Doanh thu dự kiến chỉ tính giao dịch thành công của đơn đã xác nhận.
WITH detail AS (
    SELECT booking_id, sum(subtotal) AS tickets FROM booking_details GROUP BY booking_id
), sales AS (
    SELECT b.event_id, p.amount, coalesce(b.ticket_amount,d.tickets) AS tickets,
           coalesce(b.commission_amount,round(d.tickets*0.05,0)) AS commission
    FROM bookings b JOIN detail d ON d.booking_id=b.id JOIN payments p ON p.booking_id=b.id
    WHERE b.event_id NOT IN (101,104,105,106,107) AND b.status='CONFIRMED'
      AND p.status='SUCCESS' AND p.amount=b.total_amount
      AND p.payment_date IS NOT NULL AND p.transaction_id IS NOT NULL
)
SELECT event_id, count(*) AS paid_orders, sum(amount) AS gross, sum(tickets) AS ticket_amount,
       sum(amount-tickets) AS service_fees, sum(commission) AS commission,
       sum(tickets-commission) AS organizer, sum(amount-tickets+commission) AS platform
FROM sales GROUP BY ROLLUP(event_id) ORDER BY event_id NULLS LAST;

-- 4. Chưa xác định được đơn vị tổ chức hoặc kết quả từ cổng thanh toán.
SELECT id,title FROM events WHERE id NOT IN (101,104,105,106,107)
  AND nullif(trim(organizer_name),'') IS NULL ORDER BY id;
SELECT b.id AS booking_id,b.status AS booking_status,p.id AS payment_id,p.status AS payment_status
FROM bookings b JOIN payments p ON p.booking_id=b.id
WHERE b.status IN ('EXPIRED','CANCELLED') AND p.status='PENDING';
ROLLBACK;
