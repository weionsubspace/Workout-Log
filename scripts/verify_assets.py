#!/usr/bin/env python3
import json
from pathlib import Path

assets = Path(__file__).resolve().parents[1] / "app/src/main/assets"
catalog = json.loads((assets / "exercises.json").read_text())
assert len(catalog) == 302
assert len({item["id"] for item in catalog}) == len(catalog)
kinds = {"WEIGHT_REPS", "BODYWEIGHT_REPS", "ASSISTED_BODYWEIGHT", "DURATION", "DISTANCE_DURATION"}
for item in catalog:
    assert item["kind"] in kinds
    for frame in range(1, 4):
        path = assets / "guide" / item["slug"] / f"frame-{frame}.svg"
        assert path.is_file(), path
        assert "<svg" in path.read_text(), path
for name in ["LICENSE-ASSETS", "ATTRIBUTION.md", "LICENSES.md", "catalog-revision.txt"]:
    assert (assets / "licenses" / name).is_file(), name
manifest = (assets.parent / "AndroidManifest.xml").read_text()
assert "android.permission.INTERNET" not in manifest
assert 'android:allowBackup="false"' in manifest
print("Verified 302 exercises, 906 offline frames, attribution files, and the offline app manifest.")
