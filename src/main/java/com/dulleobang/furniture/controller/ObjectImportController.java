package com.dulleobang.furniture.controller;

import com.dulleobang.common.contract.JsonInput;
import com.dulleobang.common.json.StrictJson;
import com.dulleobang.furniture.dto.ObjectImportRequest;
import com.dulleobang.furniture.service.SpaceObjectImportService;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class ObjectImportController {
  private final JsonInput input;
  private final SpaceObjectImportService imports;

  public ObjectImportController(JsonInput input, SpaceObjectImportService imports) {
    this.input = input;
    this.imports = imports;
  }

  @PostMapping("/api/furniture/object-imports")
  public ResponseEntity<Void> save(
      Principal actor,
      @RequestBody(required = false) byte[] body,
      @RequestHeader(value = "Content-Type", required = false) String type,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    var json = input.readMobile(body, type, "ObjectImportRequest");
    imports.save(
        UUID.fromString(actor.getName()), key, StrictJson.bind(json, ObjectImportRequest.class));
    return ResponseEntity.noContent().build();
  }
}
