package com.dulleobang.furniture.service;

import com.dulleobang.common.exception.ApiException;
import com.dulleobang.common.idempotency.StoredResponse;
import com.dulleobang.common.idempotency.service.IdempotencyService;
import com.dulleobang.common.json.StrictJson;
import com.dulleobang.furniture.dto.ObjectImportRequest;
import com.dulleobang.furniture.repository.SpaceObjectImportRepository;
import com.dulleobang.listing.service.ListingAccessService;
import com.dulleobang.space.service.SpaceQueryService;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class SpaceObjectImportService {
  private final ListingAccessService listings;
  private final SpaceQueryService spaces;
  private final FurnitureQueryService furniture;
  private final SpaceObjectImportRepository repository;
  private final ImportedFurniturePublisher publisher;
  private final IdempotencyService idempotency;

  public SpaceObjectImportService(
      ListingAccessService listings,
      SpaceQueryService spaces,
      FurnitureQueryService furniture,
      SpaceObjectImportRepository repository,
      ImportedFurniturePublisher publisher,
      IdempotencyService idempotency) {
    this.listings = listings;
    this.spaces = spaces;
    this.furniture = furniture;
    this.repository = repository;
    this.publisher = publisher;
    this.idempotency = idempotency;
  }

  public void save(UUID actor, String key, ObjectImportRequest request) {
    idempotency.execute(
        actor.toString(),
        "POST",
        "/api/furniture/object-imports",
        key,
        StrictJson.stringify(request),
        () -> {
          furniture.requireTenant(actor);
          listings.get(actor, request.listingId(), true, false, false);
        },
        () -> {
          saveBatch(actor, request);
          return new StoredResponse(204, "", Map.of());
        });
  }

  private void saveBatch(UUID actor, ObjectImportRequest request) {
    // The listing row serializes concurrent imports and changes to the current space.
    var listing = listings.get(actor, request.listingId(), true, true, false);
    if (listing.status().equals("ARCHIVED")) throw new ApiException(409, "INVALID_STATE");
    var bundle = spaces.get(listing, null, true).bundle();
    var objects = new HashMap<String, JsonNode>();
    var models = new HashMap<String, UUID>();
    for (var object : bundle.path("objects")) objects.put(object.path("objectId").asText(), object);
    for (var source : bundle.path("meshSource").path("objectAssets"))
      models.put(
          source.path("objectId").asText(),
          UUID.fromString(source.path("asset").path("fileId").asText()));
    validateItems(request.objects(), objects);
    for (var item : request.objects()) {
      if (repository.hasLiveImport(listing.id(), item.objectId())) continue;
      String id = item.objectId().toString();
      UUID created = publisher.create(actor, listing.id(), item, objects.get(id), models.get(id));
      repository.record(listing.id(), item.objectId(), created);
    }
  }

  private void validateItems(List<ObjectImportRequest.Item> items, Map<String, JsonNode> objects) {
    var seen = new HashSet<UUID>();
    for (var item : items) {
      if (!seen.add(item.objectId())) throw new ApiException(422, "DUPLICATE_ID");
      if (item.name().isEmpty()) throw new ApiException(422, "VALIDATION_FAILED");
      var object = objects.get(item.objectId().toString());
      if (object == null) throw new ApiException(422, "UNKNOWN_OBJECT");
      if (!object.path("removable").asBoolean()
          || !object.path("ownershipType").asText().equals("PERSONAL"))
        throw new ApiException(422, "OBJECT_NOT_REMOVABLE");
    }
  }
}
