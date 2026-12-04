package com.dulleobang.hotclip.service;

import com.dulleobang.infrastructure.capture.CaptureMovieReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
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
    return encode(
        clip,
        directory,
        rank,
        List.of(
            "-framerate",
            String.valueOf(clip.fps()),
            "-start_number",
            "0",
            "-i",
            "frame-%03d.jpg"));
  }

  Path encodeMovie(
      HotClipSelection.Window clip, Path directory, int rank, CaptureMovieReader.Movie movie)
      throws IOException {
    String offset =
        String.format(Locale.ROOT, "%.6f", (clip.startUs() - movie.startUs()) / 1_000_000.0);
    String videoFilter =
        "fps="
            + clip.fps()
            + ":start_time=0"
            + ",scale=1280:720:force_original_aspect_ratio=decrease:force_divisible_by=2"
            + ",pad=1280:720:(ow-iw)/2:(oh-ih)/2,setsar=1"
            + ",tpad=stop_mode=clone:stop_duration=0.1";
    return encode(
        clip,
        directory,
        rank,
        List.of(
            "-protocol_whitelist",
            "file",
            "-ss",
            offset,
            "-f",
            "mov",
            "-i",
            movie.path().toString(),
            "-map",
            "0:v:0",
            "-vf",
            videoFilter));
  }

  private Path encode(HotClipSelection.Window clip, Path directory, int rank, List<String> input)
      throws IOException {
    String filename = "clip-" + rank + ".mp4";
    String frameCount = String.valueOf(clip.images().size());
    var progress = directory.resolve("clip-" + rank + ".progress");
    var command =
        new ArrayList<>(
            List.of(
                ffmpeg,
                "-nostdin",
                "-hide_banner",
                "-loglevel",
                "error",
                "-nostats",
                "-progress",
                "pipe:1",
                "-y",
                "-filter_threads",
                "1",
                "-threads",
                "1"));
    command.addAll(input);
    command.addAll(
        List.of(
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
            filename));
    var process =
        new ProcessBuilder(command)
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
    String actualFrames =
        Files.readAllLines(progress).stream()
            .filter(line -> line.startsWith("frame="))
            .reduce((previous, current) -> current)
            .orElse("");
    if (!actualFrames.equals("frame=" + frameCount)) throw new IOException("Incomplete hot clip");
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
