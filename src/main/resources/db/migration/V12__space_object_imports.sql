CREATE TABLE space_object_imports (
    listing_id uuid NOT NULL REFERENCES listings(listing_id) ON DELETE CASCADE,
    object_id uuid NOT NULL,
    furniture_id uuid NOT NULL UNIQUE REFERENCES furniture(furniture_id) ON DELETE CASCADE,
    PRIMARY KEY (listing_id, object_id)
);
