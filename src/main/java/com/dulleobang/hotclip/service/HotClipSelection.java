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
  static final int FPS = 24;
  static final int DURATION_MS = 3_000;
  static final int FRAME_COUNT = FPS * DURATION_MS / 1_000;
  static final int LIMIT = 3;
  private static final long DURATION_US = DURATION_MS * 1_000L;
  private static final long MAX_GAP_US = 1_250_000;
  private static final int MIN_DISTINCT_IMAGES = 4;
  private static final int[] COVERAGE_SAMPLES = {0, 24, 48, 71};

  record Window(long startUs, List<HotClipCapture.Frame> images) {
    long startOffsetMs() {
      return startUs / 1_000;
    }

    boolean overlaps(Window other) {
      return Math.abs(startUs - other.startUs()) < DURATION_US;
    }
  }

  private record Candidate(
      Window window, Set<HotClipCoverage.Voxel> surface, Set<HotClipCoverage.View> views) {}

  private record Score(int newSurface, int newViews, int surface) implements Comparable<Score> {
    @Override
    public int compareTo(Score other) {
      int comparison = Integer.compare(newSurface, other.newSurface);
      if (comparison != 0) return comparison;
      comparison = Integer.compare(newViews, other.newViews);
      return comparison != 0 ? comparison : Integer.compare(surface, other.surface);
    }
  }

  List<Window> select(List<HotClipCapture.Frame> frames) throws IOException {
    var coverage = new HashMap<Integer, Set<HotClipCoverage.Voxel>>();
    List<Candidate> candidates = new ArrayList<>();
    for (int start = 0; start < frames.size(); start++) {
      var indices = resample(frames, start);
      if (!indices.isEmpty()) candidates.add(candidate(frames, indices, coverage));
    }
    var selected = new ArrayList<Window>();
    var surface = new HashSet<HotClipCoverage.Voxel>();
    var views = new HashSet<HotClipCoverage.View>();
    while (!candidates.isEmpty() && selected.size() < LIMIT) {
      var best = best(candidates, surface, views);
      selected.add(best.window());
      surface.addAll(best.surface());
      views.addAll(best.views());
      candidates.removeIf(item -> item.window().overlaps(best.window()));
    }
    return List.copyOf(selected);
  }

  private static List<Integer> resample(List<HotClipCapture.Frame> frames, int start) {
    long startUs = frames.get(start).timestampUs(), endUs = startUs + DURATION_US;
    if (frames.getLast().timestampUs() < endUs) return List.of();
    List<Integer> indices = new ArrayList<>(FRAME_COUNT);
    int current = start, distinct = 0;
    for (int output = 0; output < FRAME_COUNT; output++) {
      long timestamp = startUs + output * 1_000_000L / FPS;
      while (current + 1 < frames.size() && frames.get(current + 1).timestampUs() <= timestamp) {
        if (frames.get(current + 1).timestampUs() - frames.get(current).timestampUs() > MAX_GAP_US)
          return List.of();
        current++;
      }
      if (indices.isEmpty() || indices.getLast() != current) distinct++;
      indices.add(current);
    }
    if (distinct < MIN_DISTINCT_IMAGES || endUs - frames.get(current).timestampUs() > MAX_GAP_US)
      return List.of();
    return indices;
  }

  private static Candidate candidate(
      List<HotClipCapture.Frame> frames,
      List<Integer> indices,
      Map<Integer, Set<HotClipCoverage.Voxel>> coverage)
      throws IOException {
    var surface = new HashSet<HotClipCoverage.Voxel>();
    var views = new HashSet<HotClipCoverage.View>();
    for (int output : COVERAGE_SAMPLES) {
      int index = indices.get(output);
      var frame = frames.get(index);
      if (!coverage.containsKey(index)) coverage.put(index, HotClipCoverage.visible(frame));
      surface.addAll(coverage.get(index));
      views.add(HotClipCoverage.viewpoint(frame));
    }
    var images = indices.stream().map(frames::get).toList();
    return new Candidate(new Window(images.getFirst().timestampUs(), images), surface, views);
  }

  private static Candidate best(
      List<Candidate> candidates,
      Set<HotClipCoverage.Voxel> surface,
      Set<HotClipCoverage.View> views) {
    Candidate best = candidates.getFirst();
    Score bestScore = score(best, surface, views);
    for (var item : candidates.subList(1, candidates.size())) {
      var score = score(item, surface, views);
      if (score.compareTo(bestScore) > 0) {
        best = item;
        bestScore = score;
      }
    }
    return best;
  }

  private static Score score(
      Candidate item, Set<HotClipCoverage.Voxel> surface, Set<HotClipCoverage.View> views) {
    int newSurface = 0, newViews = 0;
    for (var point : item.surface()) if (!surface.contains(point)) newSurface++;
    for (var view : item.views()) if (!views.contains(view)) newViews++;
    return new Score(newSurface, newViews, item.surface().size());
  }
}
