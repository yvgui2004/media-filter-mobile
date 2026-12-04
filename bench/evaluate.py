"""Score EfficientDet-Lite0 (phone output) against desktop YOLOv8n.

Both models are mapped onto the same eight built-in tags and compared
image-by-image on the 100-image COCO benchmark set.

Usage:
  python -I evaluate.py --pred-effic ../bench-data/predictions.json
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

BENCH_ROOT = Path(__file__).resolve().parent.parent
DATA_ROOT = BENCH_ROOT / "bench-data"
DEFAULT_LABELS = DATA_ROOT / "labels.json"
DEFAULT_IMAGES = DATA_ROOT / "images"
DESKTOP_SRC = Path(r"C:\Users\14934\Desktop\media-filter-ai\src")
DESKTOP_MODEL = Path(r"C:\Users\14934\Desktop\media-filter-ai\models\yolov8n_fp32.onnx")

TAGS = ["person", "screen", "computer", "phone", "food", "cat", "dog", "car"]
INPUT_SIZE = 640
PAD = 114


def load_predictions(path: Path) -> dict[str, set[str]]:
    data = json.loads(path.read_text(encoding="utf-8"))
    return {item["file"]: set(item["tags"]) for item in data["images"]}


def letterbox(path: Path) -> np.ndarray:
    image = Image.open(path).convert("RGB")
    width, height = image.size
    scale = min(INPUT_SIZE / width, INPUT_SIZE / height)
    new_size = (max(1, round(width * scale)), max(1, round(height * scale)))
    resized = image.resize(new_size, Image.Resampling.BILINEAR)
    canvas = Image.new("RGB", (INPUT_SIZE, INPUT_SIZE), (PAD, PAD, PAD))
    canvas.paste(resized, ((INPUT_SIZE - new_size[0]) // 2, (INPUT_SIZE - new_size[1]) // 2))
    return np.asarray(canvas, dtype=np.uint8)


def run_yolo(images: list[str], images_dir: Path) -> dict[str, set[str]]:
    sys.path.insert(0, str(DESKTOP_SRC))
    from mediafilter.core.tagger import COCO_TO_TAG_ID, Detector  # noqa: PLC0415

    detector = Detector(DESKTOP_MODEL, threads=4, conf=0.25, iou=0.45, device="cpu")
    predictions = {}
    for index, name in enumerate(images, 1):
        path = images_dir / name
        if not path.is_file():
            continue
        frame = letterbox(path)
        tags = {
            COCO_TO_TAG_ID[det.name]
            for det in detector.detect(frame)
            if det.name in COCO_TO_TAG_ID
        }
        predictions[name] = tags
        if index % 20 == 0:
            print(f"  yolo {index}/{len(images)}")
    return predictions


def tag_scores(
    gt: dict[str, set[str]],
    pred: dict[str, set[str]],
    names: list[str],
    tags: list[str],
):
    rows = {}
    for tag in tags:
        tp = sum(tag in gt[name] and tag in pred.get(name, set()) for name in names)
        fp = sum(tag not in gt[name] and tag in pred.get(name, set()) for name in names)
        fn = sum(tag in gt[name] and tag not in pred.get(name, set()) for name in names)
        precision = tp / (tp + fp) if tp + fp else 0.0
        recall = tp / (tp + fn) if tp + fn else 0.0
        f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
        rows[tag] = {
            "support": tp + fn,
            "predicted": tp + fp,
            "tp": tp, "fp": fp, "fn": fn,
            "precision": precision, "recall": recall, "f1": f1,
        }
    return rows


def aggregate(rows: dict[str, dict]) -> dict[str, float]:
    tp = sum(row["tp"] for row in rows.values())
    fp = sum(row["fp"] for row in rows.values())
    fn = sum(row["fn"] for row in rows.values())
    precision = tp / (tp + fp) if tp + fp else 0.0
    recall = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    return {
        "micro_precision": precision,
        "micro_recall": recall,
        "micro_f1": f1,
        "macro_recall": sum(row["recall"] for row in rows.values()) / len(rows),
        "macro_precision": sum(row["precision"] for row in rows.values()) / len(rows),
        "macro_f1": sum(row["f1"] for row in rows.values()) / len(rows),
    }


def marked_table(effic: dict, yolo: dict, tags: list[str]) -> str:
    lines = [
        "| 标签 | 正样本 | EfficientDet P / R / F1 | YOLOv8n P / R / F1 | 召回差 (pp) |",
        "|---|---:|---|---|---:|",
    ]
    for tag in tags:
        e = effic[tag]
        y = yolo[tag]
        delta = (e["recall"] - y["recall"]) * 100
        lines.append(
            f"| {tag} | {e['support']} | {e['precision']:.2f} / {e['recall']:.2f} / {e['f1']:.2f} "
            f"| {y['precision']:.2f} / {y['recall']:.2f} / {y['f1']:.2f} | {delta:+.1f} |"
        )
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--labels", type=Path, default=DEFAULT_LABELS)
    parser.add_argument("--images-dir", type=Path, default=DEFAULT_IMAGES)
    parser.add_argument("--tags", default=",".join(TAGS))
    parser.add_argument("--title", default="COCO 100 张 8 类对比")
    parser.add_argument("--pred-effic", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=DATA_ROOT / "report.md")
    parser.add_argument("--json-out", type=Path, default=DATA_ROOT / "report.json")
    parser.add_argument("--skip-yolo", action="store_true")
    parser.add_argument("--yolo-out", type=Path, default=DATA_ROOT / "yolo_predictions.json")
    args = parser.parse_args()
    tags = [tag.strip() for tag in args.tags.split(",") if tag.strip()]

    labels_data = json.loads(args.labels.read_text(encoding="utf-8"))
    gt = {name: set(tags_) for name, tags_ in labels_data["images"].items()}
    effic = load_predictions(args.pred_effic)

    if args.skip_yolo and args.yolo_out.is_file():
        yolo = load_predictions(args.yolo_out)
    else:
        print("running desktop YOLOv8n ...")
        yolo = run_yolo(list(gt), args.images_dir)
        args.yolo_out.write_text(json.dumps({
            "model": "yolov8n_fp32",
            "scoreThreshold": 0.25,
            "images": [{"file": name, "tags": sorted(tag_set)} for name, tag_set in yolo.items()],
        }, indent=2, ensure_ascii=False), encoding="utf-8")

    names = [name for name in gt if name in effic and name in yolo]
    missing = sorted(set(gt) - set(names))
    if missing:
        print(f"warning: {len(missing)} images missing predictions, e.g. {missing[:3]}", file=sys.stderr)

    effic_rows = tag_scores(gt, effic, names, tags)
    yolo_rows = tag_scores(gt, yolo, names, tags)
    effic_agg = aggregate(effic_rows)
    yolo_agg = aggregate(yolo_rows)
    recall_drop = (yolo_agg["macro_recall"] - effic_agg["macro_recall"]) * 100

    report = [
        f"# {args.title}",
        "",
        f"- 样本：{len(names)} 张（COCO val2017，标注协议见 `labels.json`）",
        f"- 评估标签：{', '.join(tags)}",
        "- 判定：图像级标签集合，两模型置信度阈值均为 0.25，输入为整张图。",
        "- EfficientDet-Lite0 int8：手机端 MediaPipe，原图最长边 ≤1280。",
        "- YOLOv8n fp32：桌面 ONNX Runtime，640×640 letterbox。",
        "",
        marked_table(effic_rows, yolo_rows, tags),
        "",
        "召回差 = EfficientDet - YOLOv8n（负值表示 EfficientDet 更低）。",
        "",
        "## 总体",
        "",
        "| 指标 | EfficientDet-Lite0 | YOLOv8n | 差值 |",
        "|---|---:|---:|---:|",
    ]
    for key, label in [
        ("micro_precision", "微平均精确率"),
        ("micro_recall", "微平均召回率"),
        ("micro_f1", "微平均 F1"),
        ("macro_precision", "宏平均精确率"),
        ("macro_recall", "宏平均召回率"),
        ("macro_f1", "宏平均 F1"),
    ]:
        diff = (effic_agg[key] - yolo_agg[key]) * 100
        report.append(f"| {label} | {effic_agg[key]:.3f} | {yolo_agg[key]:.3f} | {diff:+.1f} pp |")
    report += [
        "",
        f"**召回下降：{recall_drop:+.1f} 个百分点**（YOLOv8n - EfficientDet；"
        "正值表示 EfficientDet 更低）。",
        "",
        f"判定门限：召回下降 ≤ 10 pp。结果：{'通过' if recall_drop <= 10 else '未通过'}。",
    ]
    args.out.write_text("\n".join(report) + "\n", encoding="utf-8")
    args.json_out.write_text(json.dumps({
        "images": len(names),
        "efficientdet": {"perTag": effic_rows, "aggregate": effic_agg},
        "yolov8n": {"perTag": yolo_rows, "aggregate": yolo_agg},
        "macroRecallDropPp": recall_drop,
        "passed": recall_drop <= 10,
    }, indent=2, ensure_ascii=False), encoding="utf-8")
    print("\n".join(report))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
