package com.dulleobang.hotclip.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class HotClipRepository {
  public record Claim(UUID listingId, UUID captureId, int attempt) {}

  public record Row(UUID captureId, String status, UUID fileId, long startOffsetMs, int fps) {}

  private final JdbcTemplate jdbc;

  public HotClipRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // Capture submission already holds the listing lock. Removing the asset records also
  // invalidates old URLs and lets the existing deletion queue reclaim their bytes.
  public void enqueue(UUID listing, UUID capture, Instant now) {
    jdbc.update(
        """
        DELETE FROM assets a USING listing_hot_clips c
        WHERE c.listing_id=? AND c.file_id=a.file_id
        """,
        listing);
    jdbc.update(
        """
        INSERT INTO listing_hot_clip_jobs(listing_id,capture_id,status,available_at)
        VALUES(?,?,'QUEUED',?)
        ON CONFLICT(listing_id) DO UPDATE
        SET capture_id=EXCLUDED.capture_id,status='QUEUED',attempt_no=0,
            available_at=EXCLUDED.available_at
        """,
        listing,
        capture,
        Timestamp.from(now));
  }

  public Optional<Claim> claim(Instant now) {
    jdbc.update(
        """
        UPDATE listing_hot_clip_jobs SET status='FAILED'
        WHERE status='RUNNING' AND attempt_no=3 AND available_at<=?
        """,
        Timestamp.from(now));
    return jdbc
        .query(
            """
            WITH candidate AS (
                SELECT j.listing_id FROM listing_hot_clip_jobs j JOIN listings l USING(listing_id)
                WHERE j.status IN ('QUEUED','RUNNING') AND j.attempt_no<3
                  AND j.available_at<=? AND l.deleted_at IS NULL
                ORDER BY j.available_at,j.listing_id LIMIT 1 FOR UPDATE OF j SKIP LOCKED
            )
            UPDATE listing_hot_clip_jobs j
            SET status='RUNNING',attempt_no=j.attempt_no+1,available_at=?
            FROM candidate WHERE j.listing_id=candidate.listing_id
            RETURNING j.listing_id,j.capture_id,j.attempt_no
            """,
            (rs, i) ->
                new Claim(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3)),
            Timestamp.from(now),
            Timestamp.from(now.plusSeconds(600)))
        .stream()
        .findFirst();
  }

  public boolean lockClaim(Claim job, Instant now) {
    return !jdbc.queryForList(
            """
            SELECT listing_id FROM listing_hot_clip_jobs
            WHERE listing_id=? AND capture_id=? AND attempt_no=? AND status='RUNNING'
              AND available_at>? FOR UPDATE
            """,
            job.listingId(),
            job.captureId(),
            job.attempt(),
            Timestamp.from(now))
        .isEmpty();
  }

  public void finish(Claim job, String status, Instant available) {
    jdbc.update(
        """
        UPDATE listing_hot_clip_jobs SET status=?,available_at=?
        WHERE listing_id=? AND capture_id=? AND attempt_no=? AND status='RUNNING'
        """,
        status,
        Timestamp.from(available),
        job.listingId(),
        job.captureId(),
        job.attempt());
  }

  public void add(UUID listing, int rank, UUID file, long startOffsetMs, int fps) {
    jdbc.update(
        "INSERT INTO listing_hot_clips(listing_id,rank,file_id,start_offset_ms,fps)"
            + " VALUES(?,?,?,?,?)",
        listing,
        rank,
        file,
        startOffsetMs,
        fps);
  }

  public List<Row> read(UUID listing) {
    return jdbc.query(
        """
        SELECT j.capture_id,j.status,c.file_id,c.start_offset_ms,c.fps
        FROM listing_hot_clip_jobs j LEFT JOIN listing_hot_clips c USING(listing_id)
        WHERE j.listing_id=? ORDER BY c.rank
        """,
        (rs, i) ->
            new Row(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getObject(3, UUID.class),
                rs.getLong(4),
                rs.getInt(5)),
        listing);
  }
}
