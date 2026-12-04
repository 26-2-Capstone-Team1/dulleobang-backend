package com.dulleobang.hotclip.service;

import com.dulleobang.capture.domain.CaptureRecord;
import com.dulleobang.capture.repository.CaptureRepository;
import com.dulleobang.common.exception.ApiException;
import com.dulleobang.hotclip.repository.HotClipRepository;
import com.dulleobang.infrastructure.capture.CaptureMovieReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

@Service
public class HotClipProcessor {
  private static final Logger log = LoggerFactory.getLogger(HotClipProcessor.class);

  private final HotClipRepository jobs;
  private final CaptureRepository captures;
  private final HotClipCapture input;
  private final HotClipSelection selection;
  private final HotClipEncoder encoder;
  private final HotClipPublisher publisher;
  private final Clock clock;

  HotClipProcessor(
      HotClipRepository jobs,
      CaptureRepository captures,
      HotClipCapture input,
      HotClipSelection selection,
      HotClipEncoder encoder,
      HotClipPublisher publisher,
      Clock clock) {
    this.jobs = jobs;
    this.captures = captures;
    this.input = input;
    this.selection = selection;
    this.encoder = encoder;
    this.publisher = publisher;
    this.clock = clock;
  }

  public void runNext() {
    jobs.claim(clock.instant()).ifPresent(this::process);
  }

  private void process(HotClipRepository.Claim claim) {
    try {
      var capture = captures.find(claim.captureId()).orElse(null);
      if (capture == null) return;
      var clips = selection.select(input.read(capture.session()));
      if (clips.isEmpty()) jobs.finish(claim, "NOT_AVAILABLE", clock.instant());
      else render(claim, capture, clips);
    } catch (IOException | RuntimeException ex) {
      log.warn(
          "Hot clip processing failed for capture {}, attempt {}",
          claim.captureId(),
          claim.attempt(),
          ex);
      boolean retry = claim.attempt() < 3;
      jobs.finish(claim, retry ? "QUEUED" : "FAILED", clock.instant().plusSeconds(retry ? 30 : 0));
    }
  }

  private void render(
      HotClipRepository.Claim claim, CaptureRecord capture, List<HotClipSelection.Window> clips)
      throws IOException {
    var directory = Files.createTempDirectory("dulleobang-hotclip-");
    try {
      var movie = readMovie(capture, directory);
      var videos = new ArrayList<HotClipPublisher.Rendered>();
      for (var clip : clips) {
        var video = encode(clip, directory, videos.size(), movie);
        videos.add(new HotClipPublisher.Rendered(video, clip.startOffsetMs(), clip.fps()));
      }
      publisher.publish(claim, videos);
    } finally {
      try {
        FileSystemUtils.deleteRecursively(directory);
      } catch (IOException ex) {
        log.warn("Temporary hot clip directory could not be removed", ex);
      }
    }
  }

  private CaptureMovieReader.Movie readMovie(CaptureRecord capture, Path directory) {
    try {
      return input.movie(capture, directory);
    } catch (IOException | ApiException ex) {
      log.warn("Capture movie unavailable for capture {}", capture.id(), ex);
      return null;
    }
  }

  private Path encode(
      HotClipSelection.Window clip, Path directory, int rank, CaptureMovieReader.Movie movie)
      throws IOException {
    long endUs = clip.startUs() + HotClipSelection.DURATION_MS * 1_000L;
    if (movie != null && movie.covers(clip.startUs(), endUs)) {
      try {
        return encoder.encodeMovie(clip, directory, rank, movie);
      } catch (IOException ex) {
        if (Thread.currentThread().isInterrupted()) throw ex;
        log.warn("Falling back to capture photos for hot clip {}", rank, ex);
      }
    }
    return encoder.encode(clip, directory, rank);
  }
}
