CREATE TABLE listing_hot_clip_jobs (
    listing_id uuid PRIMARY KEY REFERENCES listings ON DELETE CASCADE,
    capture_id uuid NOT NULL UNIQUE REFERENCES captures ON DELETE CASCADE,
    status text NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'READY', 'NOT_AVAILABLE', 'FAILED')),
    attempt_no integer NOT NULL DEFAULT 0 CHECK (attempt_no BETWEEN 0 AND 3),
    available_at timestamptz NOT NULL
);

CREATE INDEX listing_hot_clip_jobs_pending
    ON listing_hot_clip_jobs (available_at, listing_id)
    WHERE status IN ('QUEUED', 'RUNNING');

CREATE TABLE listing_hot_clips (
    listing_id uuid NOT NULL REFERENCES listing_hot_clip_jobs ON DELETE CASCADE,
    rank integer NOT NULL CHECK (rank BETWEEN 0 AND 2),
    file_id uuid NOT NULL UNIQUE REFERENCES assets ON DELETE CASCADE,
    start_offset_ms bigint NOT NULL CHECK (start_offset_ms >= 0),
    PRIMARY KEY (listing_id, rank)
);
