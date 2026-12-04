package com.dulleobang.capture.validation;

import com.fasterxml.jackson.databind.JsonNode;

public final class CaptureVideoFormat {
  public static final int MAX_FPS = 120;

  private CaptureVideoFormat() {}

  public static Integer configuredFps(JsonNode capture) {
    var fps = capture.path("videoFps");
    if (!fps.isIntegralNumber() || !fps.canConvertToInt()) return null;
    int rate = fps.asInt();
    return rate >= 1 && rate <= MAX_FPS ? rate : null;
  }
}
