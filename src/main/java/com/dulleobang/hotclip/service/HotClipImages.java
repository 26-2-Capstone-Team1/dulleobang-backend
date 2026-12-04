package com.dulleobang.hotclip.service;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;

final class HotClipImages {
  private static final int WIDTH = 1280;
  private static final int HEIGHT = 720;

  record Sample(BufferedImage image, int width, int height, int dx, int dy, int ox, int oy) {
    double colorX(int x, int colorWidth) {
      return (x * dx + ox + 0.5) * colorWidth / width - 0.5;
    }

    double colorY(int y, int colorHeight) {
      return (y * dy + oy + 0.5) * colorHeight / height - 0.5;
    }
  }

  private HotClipImages() {}

  static Sample sample(Path source, int maxWidth, int maxHeight, boolean preserveAspect)
      throws IOException {
    try (var input = ImageIO.createImageInputStream(source.toFile())) {
      if (input == null) throw new IOException("Cannot open a capture image");
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw new IOException("Invalid capture image");
      var reader = readers.next();
      try {
        reader.setInput(input, true, true);
        int width = reader.getWidth(0), height = reader.getHeight(0);
        int dx = Math.ceilDiv(width, maxWidth), dy = Math.ceilDiv(height, maxHeight);
        if (preserveAspect) dx = dy = Math.max(dx, dy);
        int ox = Math.min(dx / 2, width - 1), oy = Math.min(dy / 2, height - 1);
        var parameters = reader.getDefaultReadParam();
        parameters.setSourceSubsampling(dx, dy, ox, oy);
        return new Sample(reader.read(0, parameters), width, height, dx, dy, ox, oy);
      } finally {
        reader.dispose();
      }
    }
  }

  static void write(Path source, Path destination) throws IOException {
    var input = sample(source, WIDTH, HEIGHT, true).image();
    var output = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    int w = input.getWidth(), h = input.getHeight();
    double scale = Math.min((double) WIDTH / w, (double) HEIGHT / h);
    int dw = (int) Math.round(w * scale), dh = (int) Math.round(h * scale);
    var graphics = output.createGraphics();
    try {
      graphics.setColor(Color.BLACK);
      graphics.fillRect(0, 0, WIDTH, HEIGHT);
      graphics.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      graphics.drawImage(input, (WIDTH - dw) / 2, (HEIGHT - dh) / 2, dw, dh, null);
    } finally {
      graphics.dispose();
    }
    if (!ImageIO.write(output, "jpg", destination.toFile()))
      throw new IOException("JPEG encoder unavailable");
  }
}
