"""Check that the public OpenAPI and runtime authorization inventory agree."""

import json
import unittest
from pathlib import Path


CONTRACT = Path(__file__).resolve().parents[1] / "src/main/resources/contract"


def read_contract(name):
    return json.loads((CONTRACT / name).read_text(encoding="utf-8"))


class PublicApiContractTest(unittest.TestCase):
    def test_public_operations_have_one_path_and_match_the_inventory(self):
        spec = read_contract("mobile-openapi.json")
        routes = read_contract("api-inventory.json")["routes"]
        routes += read_contract("extensions/sam3d.json")["routes"]
        runtime = [
            (route["method"].lower(), route["path"])
            for route in routes
            if route["path"].startswith("/api/")
            and not route["path"].startswith("/api/v1/internal/")
        ]
        documented = {
            (method, path)
            for path, operations in spec["paths"].items()
            for method, operation in operations.items()
            if isinstance(operation, dict) and "operationId" in operation
        }
        self.assertEqual(len(runtime), len(set(runtime)))
        self.assertEqual(set(runtime), documented)
        self.assertTrue(all(not path.startswith("/api/v1/") for _, path in runtime))
        for operations in spec["paths"].values():
            for operation in operations.values():
                if not isinstance(operation, dict):
                    continue
                for policy in operation.get("security", []):
                    self.assertLessEqual(
                        policy.keys(), spec["components"]["securitySchemes"].keys()
                    )

    def test_scene_object_import_and_mirrors_match_the_app(self):
        spec = read_contract("mobile-openapi.json")
        operation = spec["paths"]["/api/furniture/object-imports"]["post"]
        self.assertIn("204", operation["responses"])
        schemas = spec["components"]["schemas"]
        request = schemas["ObjectImportRequest"]
        self.assertEqual(set(request["required"]), {"listingId", "objects"})
        self.assertEqual(
            set(request["properties"]["objects"]["items"]["required"]),
            {"objectId", "name", "category"},
        )
        mesh = read_contract("extensions/pr2.json")["components"]["schemas"]
        self.assertEqual(mesh["MirrorPlane"], schemas["MirrorPlane"])
        for name in ("MobileSpace", "MobileRoomState"):
            self.assertEqual(
                schemas[name]["properties"]["mirrors"],
                mesh["Pr2MeshSource"]["properties"]["mirrors"],
            )
            self.assertNotIn("mirrors", schemas[name]["required"])

    def test_capture_and_agent_share_the_public_path_by_media_type(self):
        paths = read_contract("mobile-openapi.json")["paths"]
        for path in ("/api/listings/{listingId}/captures", "/api/furniture/{furnitureId}/captures"):
            with self.subTest(path=path):
                self.assertEqual(
                    set(paths[path]["post"]["requestBody"]["content"]),
                    {"application/zip", "application/json"},
                )
        self.assertEqual(
            set(paths["/api/users/me/agent-profile"]["post"]["requestBody"]["content"]),
            {"multipart/form-data", "application/json"},
        )

    def test_hot_clips_use_a_separate_signed_video_contract(self):
        spec = read_contract("mobile-openapi.json")
        operation = spec["paths"]["/api/listings/{listingId}/hot-clips"]["get"]
        self.assertEqual(operation["security"], [{"bearerAuth": []}])
        schemas = spec["components"]["schemas"]
        response = schemas["HotClipOverview"]["properties"]
        self.assertEqual(response["clips"]["maxItems"], 3)
        self.assertIn("PROCESSING", response["status"]["enum"])
        fields = schemas["ListingHotClip"]["properties"]
        self.assertEqual(fields["fps"]["type"], "integer")
        self.assertNotIn("const", fields["fps"])
        for filename in ("mobile-openapi.json", "v1/openapi.json"):
            manifest = read_contract(filename)["components"]["schemas"]["CameraManifest"]
            capture_rate = manifest["properties"]["videoFps"]
            self.assertEqual(capture_rate["minimum"], fields["fps"]["minimum"])
            self.assertEqual(capture_rate["maximum"], fields["fps"]["maximum"])
            self.assertNotIn("videoFps", manifest["required"])
        self.assertEqual(fields["durationMs"]["const"], 3000)
        self.assertEqual(fields["videoUri"]["format"], "uri")
