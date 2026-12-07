-- Introduce the supported 250-member ceiling without rebuilding the conversations
-- table (which is referenced by messages, members, locations, and other tables).
-- Existing groups retain their previously configured limit; new groups default to 250.
ALTER TABLE conversations ADD COLUMN participant_limit INTEGER NOT NULL DEFAULT 250
  CHECK (participant_limit BETWEEN 2 AND 250);

UPDATE conversations
SET participant_limit = max_members
WHERE max_members BETWEEN 2 AND 100;
