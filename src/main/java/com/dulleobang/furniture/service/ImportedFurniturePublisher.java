package com.dulleobang.furniture.service;

import com.dulleobang.common.json.ApiTime;
import com.dulleobang.common.json.StrictJson;
import com.dulleobang.furniture.dto.ObjectImportRequest;
import com.dulleobang.furniture.mapper.FurnitureCategoryMapper;
import com.dulleobang.furniture.repository.FurnitureRepository;
import com.dulleobang.space.repository.SpaceResultRepository;
import com.dulleobang.space.validation.BoxMesh;
import com.dulleobang.space.validation.FurnitureModelGeometry;
import com.dulleobang.space.validation.GlbValidator;
import com.dulleobang.upload.service.SignedUrlService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ImportedFurniturePublisher {
  private final FurnitureRepository furniture;
  private final SpaceResultRepository models;
  private final FurnitureModelStorage storage;
  private final SignedUrlService metadata;
  private final GlbValidator glb;
  private final Clock clock;

  public ImportedFurniturePublisher(
      FurnitureRepository furniture,
      SpaceResultRepository models,
      FurnitureModelStorage storage,
      SignedUrlService metadata,
      GlbValidator glb,
      Clock clock) {
    this.furniture = furniture;
    this.models = models;
    this.storage = storage;
    this.metadata = metadata;
    this.glb = glb;
    this.clock = clock;
  }

  public UUID create(
      UUID actor, UUID listing, ObjectImportRequest.Item item, JsonNode object, UUID source) {
    var dimensions = object.path("dimensions");
    var bounds = FurnitureModelGeometry.floorBounds(dimensions);
    byte[] collision = BoxMesh.create(dimensions);
    byte[] visual =
        source == null
            ? collision
            : FurnitureModelGeometry.fit(storage.readListingModel(listing, source), bounds);
    glb.validate(visual, false, bounds);
    var now = clock.instant();
    UUID id = UUID.randomUUID();
    furniture.create(
        id, actor, item.name(), FurnitureCategoryMapper.canonical(item.category()), null, now);
    var model = storage.save(actor, id, "MODEL", visual);
    var collider = storage.save(actor, id, "COLLISION", collision);
    var quality = (ObjectNode) StrictJson.parse("{}");
    quality.put("scaleSource", "AR_TRACKING").putNull("estimatedScaleErrorM");
    quality
        .putArray("warnings")
        .add(source == null ? "BOX_MODEL_APPROXIMATION" : "COLLISION_BOX_APPROXIMATION");
    models.initialModel(
        id,
        StrictJson.parse(
            StrictJson.stringify(
                Map.of(
                    "modelVersion",
                    1,
                    "modelAsset",
                    metadata.asset(model),
                    "collisionAsset",
                    metadata.asset(collider),
                    "dimensions",
                    dimensions,
                    "boundingBox",
                    bounds,
                    "quality",
                    quality,
                    "createdAt",
                    ApiTime.format(now)))));
    return id;
  }
}
