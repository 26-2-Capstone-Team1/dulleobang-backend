package com.dulleobang.space.validation;

import static com.dulleobang.space.validation.GlbContainerReader.*;

import com.dulleobang.common.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;

/** Accumulates world-space mesh bounds and compares them to declared dimensions. */
final class GlbBoundsValidator {
  private final GlbAccessorReader accessors;
  private final JsonNode expected;
  private final boolean collect;
  private final double[] minimum = {
    Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY
  };
  private final double[] maximum = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};

  GlbBoundsValidator(GlbAccessorReader accessors, JsonNode expected) {
    this(accessors, expected, expected != null);
  }

  GlbBoundsValidator(GlbAccessorReader accessors) {
    this(accessors, null, true);
  }

  private GlbBoundsValidator(GlbAccessorReader accessors, JsonNode expected, boolean collect) {
    this.accessors = accessors;
    this.expected = expected;
    this.collect = collect;
  }

  void include(JsonNode mesh, double[] matrix) {
    if (!collect) return;
    for (var primitive : mesh.path("primitives"))
      accessors.positions(
          accessors.get(primitive.path("attributes").path("POSITION")),
          point -> includePoint(point, matrix));
  }

  private void includePoint(double[] point, double[] matrix) {
    for (int row = 0; row < 3; row++) {
      double world = matrix[12 + row];
      for (int column = 0; column < 3; column++) world += matrix[column * 4 + row] * point[column];
      require(Double.isFinite(world));
      minimum[row] = Math.min(minimum[row], world);
      maximum[row] = Math.max(maximum[row], world);
    }
  }

  double minimum(int axis) {
    return minimum[axis];
  }

  double maximum(int axis) {
    return maximum[axis];
  }

  boolean matches(JsonNode box) {
    for (int index = 0; index < 3; index++) {
      String axis = String.valueOf("xyz".charAt(index));
      if (!Double.isFinite(minimum[index])
          || Math.abs(minimum[index] - box.path("min").path(axis).asDouble()) > .001
          || Math.abs(maximum[index] - box.path("max").path(axis).asDouble()) > .001) return false;
    }
    return true;
  }

  void validate() {
    if (expected != null && !matches(expected))
      throw new ApiException(422, "MODEL_GEOMETRY_DIMENSION_MISMATCH");
  }
}
