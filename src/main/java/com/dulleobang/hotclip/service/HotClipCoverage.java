package com.dulleobang.hotclip.service;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

final class HotClipCoverage {
  private static final int GRID_WIDTH = 24;
  private static final int GRID_HEIGHT = 18;
  private static final double VOXEL_M = 0.20;

  record Voxel(long x, long y, long z) {}

  record View(long x, long y, long z, long dx, long dy, long dz) {}

  private HotClipCoverage() {}

  static Set<Voxel> visible(HotClipCapture.Frame frame) throws IOException {
    if (frame.depth() == null) return Set.of();
    var depth = HotClipImages.sample(frame.depth(), GRID_WIDTH, GRID_HEIGHT, false);
    var confidence =
        frame.confidence() == null
            ? null
            : HotClipImages.sample(frame.confidence(), GRID_WIDTH, GRID_HEIGHT, false);
    var samples = depth.image().getRaster();
    var certainty = confidence == null ? null : confidence.image().getRaster();
    var k = frame.intrinsics();
    double fx = k.path("fx").asDouble(), fy = k.path("fy").asDouble();
    double cx = k.path("cx").asDouble(), cy = k.path("cy").asDouble();
    double[] t = frame.pose();
    var result = new HashSet<Voxel>();
    for (int y = 0; y < samples.getHeight(); y++) {
      double v = depth.colorY(y, frame.height());
      for (int x = 0; x < samples.getWidth(); x++) {
        int mm = samples.getSample(x, y, 0);
        if (mm == 0 || (certainty != null && certainty.getSample(x, y, 0) == 0)) continue;
        double u = depth.colorX(x, frame.width());
        double distance = mm / 1000.0;
        double px = (u - cx) * distance / fx, py = (cy - v) * distance / fy, pz = -distance;
        // ARKit color coordinates are down-positive. Its camera-space Y is up, and Z is back.
        result.add(
            new Voxel(
                cell(t[0] * px + t[4] * py + t[8] * pz + t[12], VOXEL_M),
                cell(t[1] * px + t[5] * py + t[9] * pz + t[13], VOXEL_M),
                cell(t[2] * px + t[6] * py + t[10] * pz + t[14], VOXEL_M)));
      }
    }
    return result;
  }

  static View viewpoint(HotClipCapture.Frame frame) {
    double[] t = frame.pose();
    return new View(
        cell(t[12], 0.5),
        cell(t[13], 0.5),
        cell(t[14], 0.5),
        bearing(t[8]),
        bearing(t[9]),
        bearing(t[10]));
  }

  private static long cell(double value, double step) {
    return (long) Math.floor(value / step);
  }

  private static long bearing(double backward) {
    return Math.round(-backward * 3);
  }
}
