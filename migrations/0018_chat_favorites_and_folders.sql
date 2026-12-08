ALTER TABLE conversation_prefs ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0;
ALTER TABLE conversation_prefs ADD COLUMN folder_name TEXT;
