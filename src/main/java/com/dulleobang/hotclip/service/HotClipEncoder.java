package com.dulleobang.hotclip.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
    var timeline = writeTimeline(clip, directory);
    String filename = "clip-" + rank + ".mp4";
    var progress = directory.resolve("ffmpeg-progress.txt");
    String frameCount = Integer.toString(clip.frameCount());
    var process =
        new ProcessBuilder(
                ffmpeg,
                "-nostdin",
                "-hide_banner",
                "-loglevel",
                "error",
                "-nostats",
                "-progress",
                "pipe:1",
                "-n",
                "-filter_threads",
                "1",
                "-threads",
                "1",
                "-f",
                "concat",
                "-safe",
                "0",
                "-protocol_whitelist",
                "file",
                "-i",
                timeline.getFileName().toString(),
                "-vf",
                "format=yuv420p,minterpolate=fps=" + clip.fps() + ":mi_mode=blend",
                "-frames:v",
                frameCount,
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
            .redirectOutput(progress.toFile())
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
    var count =
        Files.readAllLines(progress).stream()
            .filter(line -> line.startsWith("frame="))
            .reduce((a, b) -> b)
            .orElse("");
    if (!count.equals("frame=" + frameCount)) throw new IOException("Incomplete hot clip");
    return result;
  }

  private Path writeTimeline(HotClipSelection.Window clip, Path directory) throws IOException {
    var frames = clip.images();
    var timeline = new StringBuilder("ffconcat version 1.0\n");
    long endUs = clip.startUs() + HotClipSelection.DURATION_MS * 1_000L;
    for (int i = 0; i < frames.size(); i++) {
      var frame = frames.get(i);
      HotClipImages.write(frame.image(), directory.resolve(frameName(i)));
      long nextUs = i + 1 < frames.size() ? frames.get(i + 1).timestampUs() : endUs;
      appendFrame(timeline, frameName(i), nextUs - frame.timestampUs());
    }
    // minterpolate buffers lookahead. Hold the last known image through the end of the clip.
    for (int i = 0; i < 3; i++) appendFrame(timeline, frameName(frames.size() - 1), 50_000);
    return Files.writeString(directory.resolve("frames.ffconcat"), timeline);
  }

  private static String frameName(int index) {
    return String.format(Locale.ROOT, "frame-%03d.jpg", index);
  }

  private static void appendFrame(StringBuilder timeline, String name, long durationUs) {
    timeline
        .append("file '")
        .append(name)
        .append("'\noption framerate 1000\nduration ")
        .append(String.format(Locale.ROOT, "%.6f", durationUs / 1_000_000.0))
        .append('\n');
  }
}
