package com.dulleobang.hotclip.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class HotClipEncoder {
  private static final long MAX_BYTES = 12L * 1024 * 1024;
  private final String ffmpeg;

  HotClipEncoder(@Value("${dulleobang.hotclips.ffmpeg:ffmpeg}") String ffmpeg) {
    this.ffmpeg = ffmpeg;
  }

  Path encode(HotClipSelection.Window clip, Path directory, int rank) throws IOException {
    prepare(clip, directory);
    String filename = "clip-" + rank + ".mp4";
    var process =
        new ProcessBuilder(
                ffmpeg,
                "-nostdin",
                "-hide_banner",
                "-loglevel",
                "error",
                "-n",
                "-filter_threads",
                "1",
                "-threads",
                "1",
                "-framerate",
                String.valueOf(HotClipSelection.FPS),
                "-start_number",
                "0",
                "-i",
                "frame-%03d.jpg",
                "-frames:v",
                String.valueOf(HotClipSelection.FRAME_COUNT),
                "-an",
                "-c:v",
                "libx264",
                "-threads",
                "2",
                "-preset",
                "veryfast",
                "-crf",
                "23",
                "-maxrate",
                "4M",
                "-bufsize",
                "8M",
                "-pix_fmt",
                "yuv420p",
                "-movflags",
                "+faststart",
                filename)
            .directory(directory.toFile())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();
    try {
      if (!process.waitFor(45, TimeUnit.SECONDS))
        throw new IOException("Hot clip encoding timed out");
      if (process.exitValue() != 0)
        throw new IOException("FFmpeg failed with exit " + process.exitValue());
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new IOException("Hot clip encoding interrupted", ex);
    } finally {
      if (process.isAlive()) process.destroyForcibly();
    }
    Path result = directory.resolve(filename);
    long size = Files.size(result);
    if (size <= 0 || size > MAX_BYTES) throw new IOException("Unexpected hot clip byte size");
    return result;
  }

  private void prepare(HotClipSelection.Window clip, Path directory) throws IOException {
    Path previousSource = null;
    Path previousImage = null;
    for (int i = 0; i < clip.images().size(); i++) {
      Path source = clip.images().get(i).image();
      Path image = directory.resolve(String.format(Locale.ROOT, "frame-%03d.jpg", i));
      if (source.equals(previousSource))
        Files.copy(previousImage, image, StandardCopyOption.REPLACE_EXISTING);
      else HotClipImages.write(source, image);
      previousSource = source;
      previousImage = image;
    }
  }
}
