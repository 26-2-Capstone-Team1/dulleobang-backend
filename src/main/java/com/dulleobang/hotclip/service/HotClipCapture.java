package com.dulleobang.hotclip.service;

import com.dulleobang.common.json.StrictJson;
import com.dulleobang.infrastructure.storage.AssetStorage;
import com.dulleobang.upload.domain.AssetFile;
import com.dulleobang.upload.repository.UploadRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

@Component
class HotClipCapture {
  record Frame(
      long timestampUs,
      Path image,
      Path depth,
      Path confidence,
      int width,
      int height,
      JsonNode intrinsics,
      double[] pose) {}

  private final UploadRepository uploads;
  private final AssetStorage storage;

  HotClipCapture(UploadRepository uploads, AssetStorage storage) {
    this.uploads = uploads;
    this.storage = storage;
  }

  List<Frame> read(UUID session) {
    var files = uploads.files(session).stream().filter(f -> f.verified() && f.stored()).toList();
    var manifest = files.stream().filter(f -> f.role().equals("CAMERA_MANIFEST")).findFirst();
    if (manifest.isEmpty()) return List.of();
    var file = manifest.get();
    var byClient = files.stream().collect(Collectors.toMap(f -> f.clientId().toString(), f -> f));
    var frames = StrictJson.parse(storage.read(file.sha256(), file.byteSize())).path("frames");
    return StreamSupport.stream(frames.spliterator(), false)
        .filter(row -> row.path("trackingState").asText().equals("NORMAL"))
        .map(row -> frame(row, byClient))
        .filter(frame -> frame.image() != null)
        .toList();
  }

  private Frame frame(JsonNode row, Map<String, AssetFile> files) {
    var transform = row.path("cameraToWorld");
    double[] pose = new double[16];
    for (int i = 0; i < pose.length; i++) pose[i] = transform.get(i).asDouble();
    return new Frame(
        row.path("timestampUs").asLong(),
        path(files, row, "imageClientFileId", "IMAGE"),
        path(files, row, "depthClientFileId", "DEPTH"),
        path(files, row, "confidenceClientFileId", "CONFIDENCE"),
        row.path("widthPx").asInt(),
        row.path("heightPx").asInt(),
        row.path("intrinsics"),
        pose);
  }

  private Path path(Map<String, AssetFile> files, JsonNode row, String field, String role) {
    var file = files.get(row.path(field).asText());
    return file != null && file.role().equals(role) ? storage.path(file.sha256()) : null;
  }
}
