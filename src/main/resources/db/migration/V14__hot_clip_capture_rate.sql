ALTER TABLE listing_hot_clips
    ADD COLUMN fps smallint NOT NULL DEFAULT 24 CHECK (fps BETWEEN 1 AND 120);
