package com.dulleobang.furniture.dto;

import java.util.List;
import java.util.UUID;

public record ObjectImportRequest(UUID listingId, List<Item> objects) {
  public record Item(UUID objectId, String name, String category) {
    public Item {
      name = name.strip();
    }
  }
}
