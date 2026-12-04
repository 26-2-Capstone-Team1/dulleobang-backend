package com.dulleobang.hotclip.service;

import com.dulleobang.common.crypto.Hashes;
import com.dulleobang.hotclip.repository.HotClipRepository;
import com.dulleobang.infrastructure.storage.AssetStorage;
import com.dulleobang.listing.repository.ListingRepository;
import com.dulleobang.upload.domain.AssetFile;
import com.dulleobang.upload.repository.UploadRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class HotClipPublisher {
  record Rendered(Path path, long startOffsetMs, int fps) {}

  private final ListingRepository listings;
  private final HotClipRepository clips;
  private final UploadRepository uploads;
  private final AssetStorage storage;
  private final Clock clock;

  HotClipPublisher(
      ListingRepository listings,
      HotClipRepository clips,
      UploadRepository uploads,
      AssetStorage storage,
      Clock clock) {
    this.listings = listings;
    this.clips = clips;
    this.uploads = uploads;
    this.storage = storage;
    this.clock = clock;
  }

  @Transactional(rollbackFor = IOException.class)
  public void publish(HotClipRepository.Claim claim, List<Rendered> videos) throws IOException {
    var listing = listings.find(claim.listingId(), true).orElse(null);
    if (listing == null || listing.deleted() || !clips.lockClaim(claim, clock.instant())) return;
    for (int rank = 0; rank < videos.size(); rank++) {
      var video = videos.get(rank);
      var file = save(listing.owner(), claim.listingId(), rank, video.path());
      clips.add(claim.listingId(), rank, file, video.startOffsetMs(), video.fps());
    }
    clips.finish(claim, "READY", clock.instant());
  }

  private UUID save(UUID owner, UUID listing, int rank, Path video) throws IOException {
    UUID id = UUID.randomUUID();
    long size = Files.size(video);
    String sha;
    try (var input = Files.newInputStream(video)) {
      sha = Hashes.sha256(input);
    }
    try (var input = Files.newInputStream(video);
        var staged = storage.stage(input, size, sha)) {
      uploads.lockBlob(sha);
      storage.promote(staged, sha);
      uploads.add(
          new AssetFile(
              id,
              owner,
              null,
              "LISTING",
              listing,
              "HOT_CLIP",
              id,
              "hot-clip-" + (rank + 1) + ".mp4",
              "video/mp4",
              size,
              sha,
              "MP4_H264",
              "VIDEO",
              rank,
              true,
              true,
              null,
              clock.instant()));
    }
    return id;
  }
}
