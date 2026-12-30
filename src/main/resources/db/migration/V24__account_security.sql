-- Raising session_version ends every session at once, access tokens included.
ALTER TABLE users
	ADD COLUMN session_version integer NOT NULL DEFAULT 0,
	-- Encrypted. In use once totp_enabled_at is set.
	ADD COLUMN totp_secret text,
	ADD COLUMN totp_enabled_at timestamptz,
	-- The last time step used, so a code works once.
	ADD COLUMN totp_last_step bigint,
	ADD COLUMN google_subject text UNIQUE,
	ADD COLUMN pending_email text,
	ADD COLUMN pending_email_code text,
	ADD COLUMN pending_email_expires_at timestamptz,
	ADD COLUMN pending_email_attempts smallint NOT NULL DEFAULT 0;

-- One-time codes for signing in without the authenticator app. A used one is deleted.
CREATE TABLE recovery_codes (
	user_id text NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	code_hash text NOT NULL,
	PRIMARY KEY (user_id, code_hash)
);

-- A sign-in whose password was right and which still needs a code. Kept for an hour to count wrong codes.
CREATE TABLE sign_in_challenges (
	id text PRIMARY KEY,
	user_id text NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	attempts smallint NOT NULL DEFAULT 0,
	created_at timestamptz NOT NULL DEFAULT now(),
	expires_at timestamptz NOT NULL
);
CREATE INDEX sign_in_challenges_user_idx ON sign_in_challenges (user_id);

-- Browsers that have signed in before, so a new one can be reported by email.
CREATE TABLE known_devices (
	user_id text NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	device_hash text NOT NULL,
	first_seen_at timestamptz NOT NULL DEFAULT now(),
	last_seen_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (user_id, device_hash)
);

-- While sign-up did not ask for a code it still marked the address as confirmed, in the same moment. Nobody proved those.
UPDATE users SET email_verified_at = NULL
WHERE role <> 'admin' AND email_verified_at < created_at + interval '1 second';
