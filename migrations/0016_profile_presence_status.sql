ALTER TABLE users ADD COLUMN status TEXT NOT NULL DEFAULT 'Online' CHECK(status IN ('Online','Busy','Idle'));
