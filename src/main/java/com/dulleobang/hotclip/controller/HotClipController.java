package com.dulleobang.hotclip.controller;

import com.dulleobang.hotclip.service.HotClipQueryService;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HotClipController {
  private final HotClipQueryService clips;

  public HotClipController(HotClipQueryService clips) {
    this.clips = clips;
  }

  @GetMapping("/api/listings/{id}/hot-clips")
  public ResponseEntity<HotClipQueryService.Overview> get(Principal actor, @PathVariable UUID id) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(clips.get(UUID.fromString(actor.getName()), id));
  }
}
