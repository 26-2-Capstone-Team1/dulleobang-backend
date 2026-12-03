package com.dulleobang.furniture.repository;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SpaceObjectImportRepository {
  private final JdbcTemplate jdbc;

  public SpaceObjectImportRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public boolean hasLiveImport(UUID listing, UUID object) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            SELECT EXISTS (
              SELECT 1 FROM space_object_imports i
              JOIN furniture f ON f.furniture_id = i.furniture_id
              WHERE i.listing_id = ? AND i.object_id = ? AND f.deleted_at IS NULL
            )
            """,
            Boolean.class,
            listing,
            object));
  }

  public void record(UUID listing, UUID object, UUID furniture) {
    jdbc.update(
        """
        INSERT INTO space_object_imports(listing_id, object_id, furniture_id) VALUES (?, ?, ?)
        ON CONFLICT (listing_id, object_id) DO UPDATE SET furniture_id = EXCLUDED.furniture_id
        """,
        listing,
        object,
        furniture);
  }
}
