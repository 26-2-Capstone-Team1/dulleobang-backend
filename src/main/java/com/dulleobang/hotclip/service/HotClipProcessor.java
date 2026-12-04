package com.dulleobang.hotclip.service;

import com.dulleobang.capture.repository.CaptureRepository;
import com.dulleobang.hotclip.repository.HotClipRepository;
import java.io.IOException;
import java.nio.file.Files;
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
      else render(claim, clips);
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

  private void render(HotClipRepository.Claim claim, List<HotClipSelection.Window> clips)
      throws IOException {
    var directory = Files.createTempDirectory("dulleobang-hotclip-");
    try {
      var videos = new ArrayList<HotClipPublisher.Rendered>();
      for (var clip : clips) {
        var video = encoder.encode(clip, directory, videos.size());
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
}
