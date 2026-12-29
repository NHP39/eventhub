DO $$
BEGIN
    IF to_regclass('public.bookings') IS NOT NULL THEN
        ALTER TABLE public.bookings
            ADD COLUMN IF NOT EXISTS zalopay_transaction_id VARCHAR(40);

        CREATE UNIQUE INDEX IF NOT EXISTS uk_bookings_zalopay_transaction_id
            ON public.bookings (zalopay_transaction_id)
            WHERE zalopay_transaction_id IS NOT NULL;
    END IF;
END
$$;
