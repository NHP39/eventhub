ALTER TABLE events ADD COLUMN sale_start_time timestamp;
ALTER TABLE events ADD COLUMN sale_end_time timestamp;

-- Existing public dates are retained. Drafts can supply their sale window in the editor.
UPDATE events SET sale_start_time = least(coalesce(created_at, start_time), start_time - interval '1 second'),
                  sale_end_time = start_time
WHERE status IN ('PUBLISHED', 'ONGOING', 'COMPLETED', 'CANCELLED');

ALTER TABLE events ADD CONSTRAINT events_sale_window_valid CHECK (
    (sale_start_time IS NULL AND sale_end_time IS NULL)
    OR (sale_start_time IS NOT NULL AND sale_end_time IS NOT NULL
        AND sale_start_time < sale_end_time AND sale_end_time <= start_time)
);
ALTER TABLE events ADD CONSTRAINT events_time_order CHECK (start_time < end_time) NOT VALID;
ALTER TABLE ticket_categories ADD CONSTRAINT ticket_categories_quantity_consistent CHECK (
    total_quantity > 0 AND sold_quantity >= 0 AND remaining_quantity >= 0
    AND sold_quantity::bigint + remaining_quantity = total_quantity AND max_per_booking > 0 AND price >= 0
) NOT VALID;

CREATE UNIQUE INDEX zones_venue_normalized_name_unique
    ON zones(venue_id, lower(regexp_replace(btrim(name), '[[:space:]]+', ' ', 'g')));
CREATE UNIQUE INDEX ticket_categories_scope_normalized_name_unique
    ON ticket_categories(event_id, zone_id, lower(regexp_replace(btrim(name), '[[:space:]]+', ' ', 'g')));
