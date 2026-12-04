package com.dulleobang.hotclip.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class HotClipSelection {
  static final int DURATION_MS = 3_000;
  static final int LIMIT = 3;
  private static final int STANDARD_FPS = 30;
  private static final int HIGH_FPS = 60;
  private static final long DURATION_US = DURATION_MS * 1_000L;
  private static final long MAX_GAP_US = 1_250_000;
  private static final int MIN_DISTINCT_IMAGES = 4;
  private static final long[] COVERAGE_OFFSETS_US = {0, 1_000_000, 2_000_000, DURATION_US - 1};

  record Window(long startUs, int fps, List<HotClipCapture.Frame> images) {
    long startOffsetMs() {
      return startUs / 1_000;
    }

    int frameCount() {
      return fps * DURATION_MS / 1_000;
    }
  }

  private record Candidate(
      List<HotClipCapture.Frame> source,
      Set<HotClipCoverage.Voxel> surface,
      Set<HotClipCoverage.View> views) {
    long startUs() {
      return source.getFirst().timestampUs();
    }

    boolean overlaps(Candidate other) {
      return Math.abs(startUs() - other.startUs()) < DURATION_US;
    }
  }

  private record Score(int newSurface, int newViews, int surface) implements Comparable<Score> {
    @Override
    public int compareTo(Score other) {
      int comparison = Integer.compare(newSurface, other.newSurface);
      if (comparison != 0) return comparison;
      comparison = Integer.compare(newViews, other.newViews);
      return comparison != 0 ? comparison : Integer.compare(surface, other.surface);
    }
  }

  List<Window> select(HotClipCapture.Input input) throws IOException {
    var frames = input.frames();
    int fps = input.videoFps() != null && input.videoFps() >= HIGH_FPS ? HIGH_FPS : STANDARD_FPS;
    var coverage = new HashMap<Long, Set<HotClipCoverage.Voxel>>();
    List<Candidate> candidates = new ArrayList<>();
    for (int start = 0; start < frames.size(); start++) {
      var source = sourceWindow(frames, start);
      if (!source.isEmpty()) candidates.add(candidate(source, coverage));
    }
    var selected = new ArrayList<Window>();
    var surface = new HashSet<HotClipCoverage.Voxel>();
    var views = new HashSet<HotClipCoverage.View>();
    int count = disjointCount(candidates, null, LIMIT);
    while (selected.size() < count) {
      var best = best(candidates, surface, views, count - selected.size() - 1);
      selected.add(new Window(best.startUs(), fps, best.source()));
      surface.addAll(best.surface());
      views.addAll(best.views());
      candidates.removeIf(item -> item.overlaps(best));
    }
    return List.copyOf(selected);
  }

  private static List<HotClipCapture.Frame> sourceWindow(
      List<HotClipCapture.Frame> frames, int start) {
    long endUs = frames.get(start).timestampUs() + DURATION_US;
    if (frames.getLast().timestampUs() < endUs) return List.of();
    int end = start + 1;
    while (end < frames.size() && frames.get(end).timestampUs() < endUs) {
      if (frames.get(end).timestampUs() - frames.get(end - 1).timestampUs() > MAX_GAP_US)
        return List.of();
      end++;
    }
    if (end - start < MIN_DISTINCT_IMAGES || endUs - frames.get(end - 1).timestampUs() > MAX_GAP_US)
      return List.of();
    return frames.subList(start, end);
  }

  private static int atOrBefore(List<HotClipCapture.Frame> source, int index, long timestamp) {
    while (index + 1 < source.size() && source.get(index + 1).timestampUs() <= timestamp) index++;
    return index;
  }

  private static Candidate candidate(
      List<HotClipCapture.Frame> source, Map<Long, Set<HotClipCoverage.Voxel>> coverage)
      throws IOException {
    var surface = new HashSet<HotClipCoverage.Voxel>();
    var views = new HashSet<HotClipCoverage.View>();
    long startUs = source.getFirst().timestampUs();
    int index = 0;
    for (long offset : COVERAGE_OFFSETS_US) {
      index = atOrBefore(source, index, startUs + offset);
      var frame = source.get(index);
      long timestamp = frame.timestampUs();
      if (!coverage.containsKey(timestamp)) coverage.put(timestamp, HotClipCoverage.visible(frame));
      surface.addAll(coverage.get(timestamp));
      views.add(HotClipCoverage.viewpoint(frame));
    }
    return new Candidate(source, surface, views);
  }

  private static Candidate best(
      List<Candidate> candidates,
      Set<HotClipCoverage.Voxel> surface,
      Set<HotClipCoverage.View> views,
      int remaining) {
    // Every window has the same duration; the earliest one can always start a full selection.
    Candidate best = candidates.getFirst();
    Score bestScore = score(best, surface, views);
    for (var item : candidates.subList(1, candidates.size())) {
      var score = score(item, surface, views);
      if (score.compareTo(bestScore) > 0
          && disjointCount(candidates, item, remaining) == remaining) {
        best = item;
        bestScore = score;
      }
    }
    return best;
  }

  private static int disjointCount(List<Candidate> candidates, Candidate excluded, int limit) {
    if (limit == 0) return 0;
    long nextStartUs = Long.MIN_VALUE;
    int count = 0;
    for (var item : candidates) {
      if (item.startUs() < nextStartUs || (excluded != null && item.overlaps(excluded))) continue;
      nextStartUs = item.startUs() + DURATION_US;
      if (++count == limit) break;
    }
    return count;
  }

  private static Score score(
      Candidate item, Set<HotClipCoverage.Voxel> surface, Set<HotClipCoverage.View> views) {
    int newSurface = 0, newViews = 0;
    for (var point : item.surface()) if (!surface.contains(point)) newSurface++;
    for (var view : item.views()) if (!views.contains(view)) newViews++;
    return new Score(newSurface, newViews, item.surface().size());
  }
}
