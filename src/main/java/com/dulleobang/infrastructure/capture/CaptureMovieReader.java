package com.dulleobang.infrastructure.capture;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipFile;

/** Reads the optional video from an already verified capture ZIP. */
public final class CaptureMovieReader {
  private static final long MAX_BYTES = 256L * 1024 * 1024;
  private static final String FILE = "hotclip.mp4";

  public record Movie(Path path, long startUs, long endUs) {
    public boolean covers(long start, long end) {
      return start >= startUs && end <= endUs;
    }
  }

  private CaptureMovieReader() {}

  public static Movie extract(Path archive, Path directory) throws IOException {
    try (var zip = new ZipFile(archive.toFile(), Charset.forName("IBM437"))) {
      var entries = CaptureArchiveReader.entries(zip);
      var entry = entries.get(FILE);
      if (entry == null || entry.getSize() <= 0 || entry.getSize() > MAX_BYTES) return null;
      var metadata =
          CaptureArchiveReader.json(zip, entries, "meta.json", true).path("hotClipVideo");
      var poses = CaptureArchiveReader.json(zip, entries, "poses.json", true);
      double origin = poses.path(0).path("ts").asDouble(Double.NaN);
      double first = metadata.path("firstTimestamp").asDouble(Double.NaN);
      double end = metadata.path("endTimestamp").asDouble(Double.NaN);
      if (!Double.isFinite(origin)
          || !Double.isFinite(first)
          || !Double.isFinite(end)
          || end <= first
          || metadata.path("frameCount").asInt() < 2) return null;

      Path target = directory.resolve(FILE);
      var crc = new CRC32();
      try (var in = new CheckedInputStream(zip.getInputStream(entry), crc);
          var out = Files.newOutputStream(target)) {
        byte[] buffer = new byte[64 * 1024];
        long written = 0;
        int count;
        while ((count = in.read(buffer)) != -1) {
          written += count;
          if (written > entry.getSize()) throw new IOException("Invalid capture movie size");
          out.write(buffer, 0, count);
        }
        if (written != entry.getSize() || crc.getValue() != entry.getCrc())
          throw new IOException("Invalid capture movie checksum");
      }
      return new Movie(
          target, Math.round((first - origin) * 1_000_000), Math.round((end - origin) * 1_000_000));
    }
  }
}
