-- Preserve access for existing active accounts and preserve existing administrative locks.
ALTER TABLE users ADD COLUMN email_verified boolean NOT NULL DEFAULT true;
ALTER TABLE users ADD COLUMN otp_purpose varchar(10);
ALTER TABLE users ADD CONSTRAINT users_otp_purpose_valid CHECK (otp_purpose IN ('REGISTER', 'RESET'));

-- Fail on legacy collisions instead of silently merging accounts.
CREATE UNIQUE INDEX users_normalized_email_unique ON users (lower(btrim(email)));

ALTER TABLE events ADD COLUMN original_manager_id bigint REFERENCES users(id);
CREATE UNIQUE INDEX organizer_one_pending_request ON organizer_registrations (user_id) WHERE status = 'PENDING';
