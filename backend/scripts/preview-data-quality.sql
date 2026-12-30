-- Chạy riêng trong phiên PostgreSQL mới. Chỉ xem, không cài vào Flyway.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;

-- Trả về tất cả ID cùng nhóm để đối chiếu, kể cả bản đang hiển thị.
WITH normalized AS (
    SELECT id, title, manager_id, venue_id, start_time, end_time, status,
           lower(trim(regexp_replace(title, '[[:space:]]+', ' ', 'g'))) AS term
    FROM public.events
), flagged AS (
    SELECT *,
        term ~ '^([[](test|demo|seed)[]]|(test|demo|seed)(:|_|$))' AS test_tag,
        CASE WHEN manager_id IS NOT NULL AND term <> '' THEN
            count(*) OVER (PARTITION BY term, manager_id, venue_id, start_time, end_time, status)
        ELSE 1 END AS group_size
    FROM normalized
)
SELECT id, title, manager_id, venue_id, start_time, end_time, status, test_tag, group_size,
       (SELECT count(*) FROM public.bookings b WHERE b.event_id = e.id) AS bookings,
       (SELECT count(*) FROM public.payments p JOIN public.bookings b ON b.id = p.booking_id
          WHERE b.event_id = e.id) AS payments,
       (SELECT count(*) FROM public.favorite_events f WHERE f.event_id = e.id) AS favorites,
       (SELECT count(*) FROM public.event_cancellation_requests c WHERE c.event_id = e.id) AS cancellations
FROM flagged e
WHERE test_tag OR group_size > 1
ORDER BY term, manager_id, venue_id, start_time, end_time, status, id;

-- Chọn múi giờ khớp với JVM ghi created_at (timestamp không kèm múi giờ).
-- Không xuất nội dung tìm kiếm. Lượt lặp vẫn có giá trị khi xếp hạng.
WITH history AS (
    SELECT created_at, lower(trim(regexp_replace(keyword, '[[:space:]]+', ' ', 'g'))) AS term
    FROM public.search_history
), classified AS (
    SELECT term, CASE
        WHEN created_at IS NULL THEN 'unknown_date'
        WHEN created_at < (current_timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh') - interval '7 days' THEN 'older_than_week'
        WHEN term = '' THEN 'blank'
        WHEN term ~ '^([[](test|demo|seed)[]]|(test|demo|seed)(:|_|$))' THEN 'test_tag'
        ELSE 'recent'
    END AS bucket
    FROM history
)
SELECT bucket, count(*) AS searches, count(DISTINCT term) AS distinct_terms,
       count(*) - count(DISTINCT term) AS repeated_searches
FROM classified GROUP BY bucket ORDER BY bucket;

ROLLBACK;
