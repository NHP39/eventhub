DO $$
BEGIN
    IF to_regclass('public.payments') IS NOT NULL THEN
        ALTER TABLE public.payments
            DROP CONSTRAINT IF EXISTS payments_payment_method_check;

        ALTER TABLE public.payments
            ADD CONSTRAINT payments_payment_method_check
            CHECK (payment_method::text = ANY (
                ARRAY[
                    'CREDIT_CARD',
                    'BANK_TRANSFER',
                    'E_WALLET',
                    'CASH',
                    'VNPAY',
                    'ZALOPAY'
                ]::text[]
            ));
    END IF;
END
$$;
