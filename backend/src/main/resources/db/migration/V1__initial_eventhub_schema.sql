-- EventHub application schema for an empty PostgreSQL database.
-- Existing deployments have already baselined version 1. No application data is included.

CREATE TABLE public.booking_details (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone,
    quantity integer NOT NULL,
    subtotal numeric(14,2) NOT NULL,
    unit_price numeric(12,2) NOT NULL,
    updated_at timestamp(6) without time zone,
    booking_id bigint NOT NULL,
    ticket_category_id bigint NOT NULL
);

CREATE SEQUENCE public.booking_details_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.booking_details_id_seq OWNED BY public.booking_details.id;

CREATE TABLE public.bookings (
    id bigint NOT NULL,
    booking_code character varying(20) NOT NULL,
    booking_date timestamp(6) without time zone NOT NULL,
    created_at timestamp(6) without time zone,
    event_date timestamp(6) without time zone,
    is_checked_in boolean NOT NULL,
    note text,
    qr_secret_token text,
    status character varying(20) NOT NULL,
    total_amount numeric(14,2) NOT NULL,
    total_tickets integer NOT NULL,
    updated_at timestamp(6) without time zone,
    event_id bigint NOT NULL,
    user_id bigint NOT NULL,
    checked_in_ticket_tokens text,
    CONSTRAINT bookings_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'CONFIRMED'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying])::text[])))
);

CREATE SEQUENCE public.bookings_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.bookings_id_seq OWNED BY public.bookings.id;

CREATE TABLE public.event_cancellation_requests (
    id bigint NOT NULL,
    admin_note character varying(1000),
    processed_at timestamp(6) without time zone,
    reason character varying(1000) NOT NULL,
    requested_at timestamp(6) without time zone,
    status character varying(50) NOT NULL,
    total_refund_amount numeric(14,2),
    total_tickets_sold bigint,
    event_id bigint NOT NULL,
    CONSTRAINT event_cancellation_requests_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'REFUND_COMPLETED'::character varying])::text[])))
);

CREATE SEQUENCE public.event_cancellation_requests_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.event_cancellation_requests_id_seq OWNED BY public.event_cancellation_requests.id;

CREATE TABLE public.events (
    id bigint NOT NULL,
    banner_url character varying(255),
    category character varying(20) NOT NULL,
    created_at timestamp(6) without time zone,
    description text,
    end_time timestamp(6) without time zone NOT NULL,
    event_address text,
    image_url character varying(255),
    is_featured boolean NOT NULL,
    map_url character varying(255),
    organizer_description text,
    organizer_logo_url character varying(255),
    organizer_name character varying(200),
    short_description character varying(500),
    start_time timestamp(6) without time zone NOT NULL,
    status character varying(20) NOT NULL,
    thumbnail_url character varying(255),
    title character varying(300) NOT NULL,
    updated_at timestamp(6) without time zone,
    manager_id bigint,
    venue_id bigint NOT NULL,
    CONSTRAINT events_category_check CHECK (((category)::text = ANY ((ARRAY['CONCERT'::character varying, 'THEATER'::character varying, 'MUSICAL'::character varying, 'FESTIVAL'::character varying, 'CONFERENCE'::character varying, 'SPORTS'::character varying, 'WORKSHOP'::character varying, 'OTHER'::character varying])::text[]))),
    CONSTRAINT events_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PENDING_REVIEW'::character varying, 'PUBLISHED'::character varying, 'ONGOING'::character varying, 'COMPLETED'::character varying, 'CANCELLED'::character varying])::text[])))
);

CREATE SEQUENCE public.events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.events_id_seq OWNED BY public.events.id;

CREATE TABLE public.favorite_events (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    event_id bigint NOT NULL,
    user_id bigint NOT NULL
);

CREATE SEQUENCE public.favorite_events_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.favorite_events_id_seq OWNED BY public.favorite_events.id;

CREATE TABLE public.organizer_registrations (
    id bigint NOT NULL,
    admin_note text,
    created_at timestamp(6) without time zone,
    description text,
    organization_name character varying(200) NOT NULL,
    phone character varying(20),
    status character varying(20) NOT NULL,
    updated_at timestamp(6) without time zone,
    user_id bigint NOT NULL,
    CONSTRAINT organizer_registrations_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying])::text[])))
);

CREATE SEQUENCE public.organizer_registrations_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.organizer_registrations_id_seq OWNED BY public.organizer_registrations.id;

CREATE TABLE public.payments (
    id bigint NOT NULL,
    amount numeric(14,2) NOT NULL,
    created_at timestamp(6) without time zone,
    note text,
    payment_date timestamp(6) without time zone,
    payment_method character varying(20) NOT NULL,
    status character varying(20) NOT NULL,
    transaction_id character varying(100),
    updated_at timestamp(6) without time zone,
    booking_id bigint NOT NULL,
    CONSTRAINT payments_payment_method_check CHECK (((payment_method)::text = ANY (ARRAY['CREDIT_CARD'::text, 'BANK_TRANSFER'::text, 'E_WALLET'::text, 'CASH'::text, 'VNPAY'::text, 'ZALOPAY'::text]))),
    CONSTRAINT payments_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'SUCCESS'::character varying, 'FAILED'::character varying, 'REFUNDED'::character varying])::text[])))
);

CREATE SEQUENCE public.payments_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.payments_id_seq OWNED BY public.payments.id;

CREATE TABLE public.search_history (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone,
    keyword character varying(100) NOT NULL
);

CREATE SEQUENCE public.search_history_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.search_history_id_seq OWNED BY public.search_history.id;

CREATE TABLE public.seats (
    id bigint NOT NULL,
    quality_weight numeric(3,2),
    row_label character varying(10),
    seat_number character varying(10),
    zone_id bigint NOT NULL
);

CREATE SEQUENCE public.seats_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.seats_id_seq OWNED BY public.seats.id;

CREATE TABLE public.system_configs (
    config_key character varying(100) NOT NULL,
    config_value character varying(255) NOT NULL,
    description character varying(500)
);

CREATE TABLE public.ticket_categories (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone,
    description text,
    max_per_booking integer NOT NULL,
    name character varying(100) NOT NULL,
    price numeric(12,2) NOT NULL,
    remaining_quantity integer NOT NULL,
    sold_quantity integer NOT NULL,
    status character varying(20) NOT NULL,
    total_quantity integer NOT NULL,
    updated_at timestamp(6) without time zone,
    event_id bigint NOT NULL,
    zone_id bigint NOT NULL,
    CONSTRAINT ticket_categories_status_check CHECK (((status)::text = ANY ((ARRAY['AVAILABLE'::character varying, 'HELD'::character varying, 'SOLD'::character varying, 'CLOSED'::character varying])::text[])))
);

CREATE SEQUENCE public.ticket_categories_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.ticket_categories_id_seq OWNED BY public.ticket_categories.id;

CREATE TABLE public.tickets (
    id bigint NOT NULL,
    created_at timestamp(6) without time zone,
    deal_score numeric(4,2),
    hold_until timestamp(6) without time zone,
    price numeric(12,2) NOT NULL,
    status character varying(20) NOT NULL,
    updated_at timestamp(6) without time zone,
    version integer,
    event_id bigint NOT NULL,
    seat_id bigint,
    zone_id bigint NOT NULL,
    CONSTRAINT tickets_status_check CHECK (((status)::text = ANY ((ARRAY['AVAILABLE'::character varying, 'HELD'::character varying, 'SOLD'::character varying, 'CLOSED'::character varying])::text[])))
);

CREATE SEQUENCE public.tickets_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.tickets_id_seq OWNED BY public.tickets.id;

CREATE TABLE public.users (
    id bigint NOT NULL,
    avatar_url character varying(255),
    created_at timestamp(6) without time zone,
    email character varying(100) NOT NULL,
    full_name character varying(100) NOT NULL,
    is_active boolean NOT NULL,
    otp_code character varying(6),
    otp_expiry timestamp(6) without time zone,
    password character varying(255) NOT NULL,
    phone character varying(20),
    role character varying(10) NOT NULL,
    updated_at timestamp(6) without time zone,
    CONSTRAINT users_role_check CHECK (((role)::text = ANY ((ARRAY['USER'::character varying, 'MANAGER'::character varying, 'ADMIN'::character varying])::text[])))
);

CREATE SEQUENCE public.users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.users_id_seq OWNED BY public.users.id;

CREATE TABLE public.venues (
    id bigint NOT NULL,
    address text,
    city character varying(100),
    created_at timestamp(6) without time zone,
    description text,
    image_url character varying(255),
    is_active boolean NOT NULL,
    name character varying(200) NOT NULL,
    phone character varying(20),
    seat_map_image character varying(255),
    total_capacity integer,
    updated_at timestamp(6) without time zone
);

CREATE SEQUENCE public.venues_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.venues_id_seq OWNED BY public.venues.id;

CREATE TABLE public.zones (
    id bigint NOT NULL,
    capacity integer NOT NULL,
    created_at timestamp(6) without time zone,
    description text,
    is_active boolean NOT NULL,
    name character varying(100) NOT NULL,
    sort_order integer,
    type character varying(20) NOT NULL,
    updated_at timestamp(6) without time zone,
    venue_id bigint NOT NULL,
    CONSTRAINT zones_type_check CHECK (((type)::text = ANY ((ARRAY['STANDING'::character varying, 'SEATED'::character varying])::text[])))
);

CREATE SEQUENCE public.zones_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

ALTER SEQUENCE public.zones_id_seq OWNED BY public.zones.id;

ALTER TABLE ONLY public.booking_details ALTER COLUMN id SET DEFAULT nextval('public.booking_details_id_seq'::regclass);

ALTER TABLE ONLY public.bookings ALTER COLUMN id SET DEFAULT nextval('public.bookings_id_seq'::regclass);

ALTER TABLE ONLY public.event_cancellation_requests ALTER COLUMN id SET DEFAULT nextval('public.event_cancellation_requests_id_seq'::regclass);

ALTER TABLE ONLY public.events ALTER COLUMN id SET DEFAULT nextval('public.events_id_seq'::regclass);

ALTER TABLE ONLY public.favorite_events ALTER COLUMN id SET DEFAULT nextval('public.favorite_events_id_seq'::regclass);

ALTER TABLE ONLY public.organizer_registrations ALTER COLUMN id SET DEFAULT nextval('public.organizer_registrations_id_seq'::regclass);

ALTER TABLE ONLY public.payments ALTER COLUMN id SET DEFAULT nextval('public.payments_id_seq'::regclass);

ALTER TABLE ONLY public.search_history ALTER COLUMN id SET DEFAULT nextval('public.search_history_id_seq'::regclass);

ALTER TABLE ONLY public.seats ALTER COLUMN id SET DEFAULT nextval('public.seats_id_seq'::regclass);

ALTER TABLE ONLY public.ticket_categories ALTER COLUMN id SET DEFAULT nextval('public.ticket_categories_id_seq'::regclass);

ALTER TABLE ONLY public.tickets ALTER COLUMN id SET DEFAULT nextval('public.tickets_id_seq'::regclass);

ALTER TABLE ONLY public.users ALTER COLUMN id SET DEFAULT nextval('public.users_id_seq'::regclass);

ALTER TABLE ONLY public.venues ALTER COLUMN id SET DEFAULT nextval('public.venues_id_seq'::regclass);

ALTER TABLE ONLY public.zones ALTER COLUMN id SET DEFAULT nextval('public.zones_id_seq'::regclass);

ALTER TABLE ONLY public.booking_details
    ADD CONSTRAINT booking_details_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT bookings_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.event_cancellation_requests
    ADD CONSTRAINT event_cancellation_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.events
    ADD CONSTRAINT events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.favorite_events
    ADD CONSTRAINT favorite_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.organizer_registrations
    ADD CONSTRAINT organizer_registrations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.search_history
    ADD CONSTRAINT search_history_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.seats
    ADD CONSTRAINT seats_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.system_configs
    ADD CONSTRAINT system_configs_pkey PRIMARY KEY (config_key);

ALTER TABLE ONLY public.ticket_categories
    ADD CONSTRAINT ticket_categories_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.tickets
    ADD CONSTRAINT tickets_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk_6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email);

ALTER TABLE ONLY public.favorite_events
    ADD CONSTRAINT uk_favorite_user_event UNIQUE (user_id, event_id);

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT uk_lryndveuwa4k5qthti0pkmtlx UNIQUE (transaction_id);

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT uk_nuscjm6x127hkb15kcb8n56wo UNIQUE (booking_id);

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT uk_q97166k18hklq6ls46osbrftx UNIQUE (booking_code);

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.venues
    ADD CONSTRAINT venues_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.zones
    ADD CONSTRAINT zones_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.tickets
    ADD CONSTRAINT fk1f6n3pv4b80wl6gj4ra32ctxk FOREIGN KEY (seat_id) REFERENCES public.seats(id);

ALTER TABLE ONLY public.ticket_categories
    ADD CONSTRAINT fk1gvdrrce3gao9i4m6rb0xbw4x FOREIGN KEY (event_id) REFERENCES public.events(id);

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT fk2ww82bk3npaiyu9oeehwtt2q3 FOREIGN KEY (event_id) REFERENCES public.events(id);

ALTER TABLE ONLY public.tickets
    ADD CONSTRAINT fk3utafe14rupaypjocldjaj4ol FOREIGN KEY (event_id) REFERENCES public.events(id);

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fk4lsvuu8y3xvo76gd0q1u30nnj FOREIGN KEY (manager_id) REFERENCES public.users(id);

ALTER TABLE ONLY public.booking_details
    ADD CONSTRAINT fk6qmj979yku340n31al28rahe1 FOREIGN KEY (ticket_category_id) REFERENCES public.ticket_categories(id);

ALTER TABLE ONLY public.seats
    ADD CONSTRAINT fk7h81rc4x559i472rmapi41e62 FOREIGN KEY (zone_id) REFERENCES public.zones(id);

ALTER TABLE ONLY public.event_cancellation_requests
    ADD CONSTRAINT fk8ggyyfhrbjcgk49569dwqd6ig FOREIGN KEY (event_id) REFERENCES public.events(id);

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT fkc52o2b1jkxttngufqp3t7jr3h FOREIGN KEY (booking_id) REFERENCES public.bookings(id);

ALTER TABLE ONLY public.tickets
    ADD CONSTRAINT fkehg5xh2mxd6o7iva8mfqqebca FOREIGN KEY (zone_id) REFERENCES public.zones(id);

ALTER TABLE ONLY public.bookings
    ADD CONSTRAINT fkeyog2oic85xg7hsu2je2lx3s6 FOREIGN KEY (user_id) REFERENCES public.users(id);

ALTER TABLE ONLY public.ticket_categories
    ADD CONSTRAINT fkgpenpmhqhtsaadbmoynve36ce FOREIGN KEY (zone_id) REFERENCES public.zones(id);

ALTER TABLE ONLY public.zones
    ADD CONSTRAINT fkido40m0kokjwqbkgtfh4sgtc4 FOREIGN KEY (venue_id) REFERENCES public.venues(id);

ALTER TABLE ONLY public.booking_details
    ADD CONSTRAINT fkkbcan6ybv86uappnh0qtdmvas FOREIGN KEY (booking_id) REFERENCES public.bookings(id);

ALTER TABLE ONLY public.favorite_events
    ADD CONSTRAINT fkogoe86mc01hagdle047ll5qk2 FOREIGN KEY (event_id) REFERENCES public.events(id);

ALTER TABLE ONLY public.favorite_events
    ADD CONSTRAINT fkpukxnc2maedwdq9c6s33ecymh FOREIGN KEY (user_id) REFERENCES public.users(id);

ALTER TABLE ONLY public.events
    ADD CONSTRAINT fkqdxygdernwwt74hdvix9u5nr3 FOREIGN KEY (venue_id) REFERENCES public.venues(id);

ALTER TABLE ONLY public.organizer_registrations
    ADD CONSTRAINT fks3p189oa4oc5p7s6y4ipqlih9 FOREIGN KEY (user_id) REFERENCES public.users(id);
