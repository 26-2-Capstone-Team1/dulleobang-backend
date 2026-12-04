package com.dulleobang.hotclip.service;

import com.dulleobang.hotclip.repository.HotClipRepository;
import com.dulleobang.listing.service.ListingAccessService;
import com.dulleobang.space.service.SpaceQueryService;
import com.dulleobang.upload.service.AssetPresentationService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HotClipQueryService {
  public record Clip(
      UUID clipId,
      String videoUri,
      String urlExpiresAt,
      long startOffsetMs,
      int durationMs,
      int fps) {}

  public record Overview(String status, boolean spaceReady, UUID captureId, List<Clip> clips) {}

  private final ListingAccessService access;
  private final HotClipRepository clips;
  private final AssetPresentationService assets;

  public HotClipQueryService(
      ListingAccessService access, HotClipRepository clips, AssetPresentationService assets) {
    this.access = access;
    this.clips = clips;
    this.assets = assets;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Overview get(UUID actor, UUID listingId) {
    var listing = access.get(actor, listingId, false, false, false);
    boolean spaceReady = SpaceQueryService.current(listing) != null;
    var rows = clips.read(listingId);
    if (rows.isEmpty()) return new Overview("NOT_AVAILABLE", spaceReady, null, List.of());
    var job = rows.getFirst();
    String status =
        switch (job.status()) {
          case "QUEUED", "RUNNING" -> "PROCESSING";
          default -> job.status();
        };
    var videos = rows.stream().filter(row -> row.fileId() != null).map(this::present).toList();
    return new Overview(status, spaceReady, job.captureId(), videos);
  }

  private Clip present(HotClipRepository.Row row) {
    var asset = assets.present(row.fileId());
    return new Clip(
        row.fileId(),
        (String) asset.get("url"),
        (String) asset.get("urlExpiresAt"),
        row.startOffsetMs(),
        HotClipSelection.DURATION_MS,
        HotClipSelection.FPS);
  }
}
