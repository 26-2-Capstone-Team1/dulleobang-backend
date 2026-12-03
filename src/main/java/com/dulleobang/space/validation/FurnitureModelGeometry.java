package com.dulleobang.space.validation;

import static com.dulleobang.space.validation.GlbContainerReader.*;

import com.dulleobang.common.json.StrictJson;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;

/** Convert a room object's local visual mesh to a floor-centered furniture model. */
public final class FurnitureModelGeometry {
  private FurnitureModelGeometry() {}

  public static JsonNode floorBounds(JsonNode dimensions) {
    double w = dimensions.path("width").asDouble();
    double h = dimensions.path("height").asDouble();
    double d = dimensions.path("depth").asDouble();
    require(w > 0 && h > 0 && d > 0 && w <= 1000 && h <= 1000 && d <= 1000);
    return StrictJson.parse(
        StrictJson.stringify(
            Map.of(
                "min", Map.of("x", -w / 2, "y", 0, "z", -d / 2),
                "max", Map.of("x", w / 2, "y", h, "z", d / 2))));
  }

  public static byte[] fit(byte[] raw, JsonNode target) {
    var file = GlbContainerReader.read(raw, false, false);
    var doc = (ObjectNode) file.json();
    var bounds = new GlbBoundsValidator(new GlbAccessorReader(file));
    new GlbSceneValidator(doc, false, bounds).validate();
    if (bounds.matches(target)) return raw;
    double[] scale = new double[3];
    double[] translation = new double[3];
    for (int i = 0; i < 3; i++) {
      String axis = String.valueOf("xyz".charAt(i));
      double start = target.path("min").path(axis).asDouble();
      double end = target.path("max").path(axis).asDouble();
      double span = bounds.maximum(i) - bounds.minimum(i);
      require(Double.isFinite(span) && span > 1e-6);
      scale[i] = (end - start) / span;
      translation[i] = start - bounds.minimum(i) * scale[i];
    }
    addTransform(doc, scale, translation);
    return file.encode(doc);
  }

  private static void addTransform(ObjectNode doc, double[] scale, double[] translation) {
    var scenes = doc.withArray("scenes");
    var scene = (ObjectNode) scenes.get(doc.has("scene") ? index(doc.get("scene"), scenes) : 0);
    var nodes = doc.withArray("nodes");
    int adjusted = nodes.size();
    var transform = nodes.addObject();
    transform.set("children", scene.get("nodes"));
    for (double value : scale) transform.withArray("scale").add(value);
    for (double value : translation) transform.withArray("translation").add(value);
    int root = nodes.size();
    nodes.addObject().putArray("children").add(adjusted);
    scene.putArray("nodes").add(root);
  }
}
