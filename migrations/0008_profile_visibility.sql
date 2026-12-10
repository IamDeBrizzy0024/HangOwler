ALTER TABLE users ADD COLUMN profile_visibility TEXT NOT NULL DEFAULT 'public' CHECK(profile_visibility IN ('public','private'));
