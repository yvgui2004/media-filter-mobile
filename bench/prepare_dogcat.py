"""Expanded dog/cat benchmark set from COCO val2017.

All dog images (>= min_rel instance) plus 100 cat-only images (cat present,
dog absent) so dog and cat recall are not confounded by the same pictures.

Usage:
  python -I prepare_dogcat.py --download --proxy http://127.0.0.1:65532
"""

from __future__ import annotations

import argparse
import json
import random
import subprocess
import sys
from collections import defaultdict
from pathlib import Path

BENCH_ROOT = Path(__file__).resolve().parent.parent
DATA_ROOT = BENCH_ROOT / "bench-data"
SET_ROOT = DATA_ROOT / "dogset"
ANN_PATH = DATA_ROOT / "coco" / "annotations" / "instances_val2017.json"
IMAGE_DIR = SET_ROOT / "images"
LABELS_PATH = SET_ROOT / "labels.json"
URLS_PATH = SET_ROOT / "urls.txt"

CATEGORY_TO_TAG = {
    1: "person", 2: "car", 3: "car", 4: "car", 6: "car", 8: "car",
    17: "cat", 18: "dog",
    51: "food", 52: "food", 54: "food", 55: "food", 56: "food",
    57: "food", 58: "food", 59: "food", 60: "food", 61: "food",
    72: "screen", 73: "computer", 77: "phone",
}

CAT_IMAGES = 100
SEED = 20261204


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--min-rel", type=float, default=0.01)
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--proxy", default="")
    args = parser.parse_args()

    data = json.loads(ANN_PATH.read_text(encoding="utf-8"))
    images = {im["id"]: im for im in data["images"]}
    per_image = defaultdict(set)
    for ann in data["annotations"]:
        if ann.get("iscrowd"):
            continue
        tag = CATEGORY_TO_TAG.get(ann["category_id"])
        if tag is None:
            continue
        im = images[ann["image_id"]]
        rel = (ann["bbox"][2] * ann["bbox"][3]) / max(1, im["width"] * im["height"])
        if rel >= args.min_rel:
            per_image[ann["image_id"]].add(tag)

    dog_ids = sorted(image_id for image_id, tags in per_image.items() if "dog" in tags)
    cat_only = sorted(
        image_id for image_id, tags in per_image.items()
        if "cat" in tags and "dog" not in tags
    )
    rng = random.Random(SEED)
    rng.shuffle(cat_only)
    cat_ids = sorted(cat_only[:CAT_IMAGES])
    selected = sorted(dog_ids + cat_ids)

    labels = {}
    urls = []
    for image_id in selected:
        im = images[image_id]
        name = im["file_name"]
        labels[name] = sorted(per_image[image_id])
        urls.append(f"http://images.cocodataset.org/val2017/{name}")

    SET_ROOT.mkdir(parents=True, exist_ok=True)
    LABELS_PATH.write_text(json.dumps({
        "dataset": "COCO val2017",
        "protocol": f"image-level tags from non-crowd instances covering >= {args.min_rel:.1%} of image area",
        "minRel": args.min_rel,
        "selection": f"all {len(dog_ids)} dog images + {len(cat_ids)} random cat-only images",
        "images": labels,
    }, indent=2, ensure_ascii=False), encoding="utf-8")
    URLS_PATH.write_text("\n".join(urls) + "\n", encoding="utf-8")

    print(f"dog images: {len(dog_ids)}")
    print(f"cat-only images: {len(cat_ids)} (pool {len(cat_only)})")
    print(f"total: {len(labels)}")
    print(f"dog positives in set: {sum('dog' in t for t in labels.values())}")
    print(f"cat positives in set: {sum('cat' in t for t in labels.values())}")

    if args.download:
        IMAGE_DIR.mkdir(parents=True, exist_ok=True)
        failed = 0
        for index, (url, name) in enumerate(zip(urls, labels), 1):
            target = IMAGE_DIR / name
            if target.is_file() and target.stat().st_size > 0:
                continue
            cmd = ["curl", "-sL", "--max-time", "60", "-o", str(target), url]
            if args.proxy:
                cmd[1:1] = ["--proxy", args.proxy]
            result = subprocess.run(cmd)
            if result.returncode != 0 or not target.is_file() or target.stat().st_size == 0:
                failed += 1
                print(f"  failed: {name}", file=sys.stderr)
            if index % 50 == 0:
                print(f"  downloaded {index}/{len(urls)}")
        print(f"download failures: {failed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
