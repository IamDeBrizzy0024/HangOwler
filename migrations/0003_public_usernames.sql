-- Public handles are distinct from private authentication identifiers.
ALTER TABLE users ADD COLUMN public_username TEXT;
UPDATE users SET public_username = username
WHERE username NOT LIKE '%@%' AND length(username) BETWEEN 3 AND 24;
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_public_username
ON users(public_username COLLATE NOCASE)
WHERE public_username IS NOT NULL;
