"""Select a 100-image COCO val2017 benchmark set for the 8 built-in tags.

Ground truth is derived from instances_val2017.json, not from either model.
Protocol: a tag counts as present when at least one non-crowd instance of a
mapped COCO category covers >= min_rel of the image area.

Usage:
  python -I prepare_coco.py --min-rel 0.01
  python -I prepare_coco.py --min-rel 0.01 --download --proxy http://127.0.0.1:65532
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
ANN_PATH = DATA_ROOT / "coco" / "annotations" / "instances_val2017.json"
IMAGE_DIR = DATA_ROOT / "images"
LABELS_PATH = DATA_ROOT / "labels.json"
URLS_PATH = DATA_ROOT / "urls.txt"

TAGS = ["person", "screen", "computer", "phone", "food", "cat", "dog", "car"]

CATEGORY_TO_TAG = {
    1: "person",
    2: "car",
    3: "car",
    4: "car",
    6: "car",
    8: "car",
    17: "cat",
    18: "dog",
    51: "food",   # bowl
    52: "food",   # banana
    54: "food",   # sandwich
    55: "food",   # orange
    56: "food",   # broccoli
    57: "food",   # carrot
    58: "food",   # hot dog
    59: "food",   # pizza
    60: "food",   # donut
    61: "food",   # cake
    72: "screen",     # tv
    73: "computer",   # laptop
    77: "phone",      # cell phone
}

POSITIVES_PER_TAG = 10
NEGATIVES = 20
SEED = 20261204


def load_ground_truth(min_rel: float):
    data = json.loads(ANN_PATH.read_text(encoding="utf-8"))
    images = {im["id"]: im for im in data["images"]}
    per_image = defaultdict(list)
    for ann in data["annotations"]:
        if ann.get("iscrowd"):
            continue
        tag = CATEGORY_TO_TAG.get(ann["category_id"])
        if tag is None:
            continue
        im = images[ann["image_id"]]
        rel = (ann["bbox"][2] * ann["bbox"][3]) / max(1, im["width"] * im["height"])
        per_image[ann["image_id"]].append((tag, rel))

    tags_by_image = {}
    for image_id, hits in per_image.items():
        strong = {tag for tag, rel in hits if rel >= min_rel}
        if strong:
            tags_by_image[image_id] = strong
    return images, per_image, tags_by_image


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--min-rel", type=float, default=0.01)
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--proxy", default="")
    args = parser.parse_args()

    if not ANN_PATH.is_file():
        print(f"missing annotations: {ANN_PATH}", file=sys.stderr)
        return 1

    images, per_image, tags_by_image = load_ground_truth(args.min_rel)
    print(f"images with any mapped category: {len(per_image)}")
    print(f"images with a >= {args.min_rel:.1%} instance: {len(tags_by_image)}")
    for tag in TAGS:
        count = sum(1 for tags in tags_by_image.values() if tag in tags)
        print(f"  {tag:9s} {count}")

    rng = random.Random(SEED)
    by_tag = {tag: [image_id for image_id, tags in tags_by_image.items() if tag in tags]
              for tag in TAGS}
    for tag in TAGS:
        rng.shuffle(by_tag[tag])

    selected: list[int] = []
    seen: set[int] = set()
    for tag in TAGS:
        taken = 0
        for image_id in by_tag[tag]:
            if image_id in seen:
                continue
            seen.add(image_id)
            selected.append(image_id)
            taken += 1
            if taken == POSITIVES_PER_TAG:
                break
        if taken < POSITIVES_PER_TAG:
            print(f"warning: only {taken} distinct images for {tag}", file=sys.stderr)

    negatives = [image_id for image_id in images if image_id not in per_image]
    rng.shuffle(negatives)
    selected.extend(negatives[:NEGATIVES])

    if len(selected) < 100:
        print(f"warning: only {len(selected)} selected, padding with extra negatives", file=sys.stderr)
        for image_id in negatives[NEGATIVES:]:
            if len(selected) >= 100:
                break
            selected.append(image_id)

    selected = selected[:100]
    labels = {}
    urls = []
    for image_id in selected:
        im = images[image_id]
        name = im["file_name"]
        labels[name] = sorted(tags_by_image.get(image_id, set()))
        urls.append(f"http://images.cocodataset.org/val2017/{name}")

    LABELS_PATH.write_text(json.dumps({
        "dataset": "COCO val2017",
        "protocol": f"image-level tags from non-crowd instances covering >= {args.min_rel:.1%} of image area",
        "minRel": args.min_rel,
        "tags": TAGS,
        "images": labels,
    }, indent=2, ensure_ascii=False), encoding="utf-8")
    URLS_PATH.write_text("\n".join(urls) + "\n", encoding="utf-8")

    counts = {tag: sum(tag in tags for tags in labels.values()) for tag in TAGS}
    print(f"\nwrote {len(labels)} labels to {LABELS_PATH}")
    print(f"tag positives: {counts}")
    print(f"negatives: {sum(not tags for tags in labels.values())}")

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
            if index % 20 == 0:
                print(f"  downloaded {index}/{len(urls)}")
        print(f"download failures: {failed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
