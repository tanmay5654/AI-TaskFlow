ALTER TABLE gmail_connections ADD COLUMN encrypted_access_token TEXT;
ALTER TABLE gmail_connections ADD COLUMN encrypted_refresh_token TEXT;
ALTER TABLE gmail_connections ADD COLUMN expires_at TIMESTAMPTZ;
ALTER TABLE gmail_connections ADD COLUMN email_address VARCHAR(254);
ALTER TABLE gmail_connections ADD COLUMN last_synced_at TIMESTAMPTZ;
ALTER TABLE gmail_connections ALTER COLUMN status SET DEFAULT 'CONNECTED';
ALTER TABLE processed_emails ADD COLUMN subject VARCHAR(500);
