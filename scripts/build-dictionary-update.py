#!/usr/bin/env python3
"""Build the in-app dictionary update (delta) from the upstream Shinjikai data.

Compares the upstream 1Selxo/Shinjikai data with the dictionary bundled in the app
(app/src/main/assets/bundled_dictionary) and writes, under docs/dictionary-updates/:

  manifest.json            version, counts, delta file info, new image list
  delta.jsonl.xz           every entry that is new or changed vs. the bundle
  images/<name>            every image that is not in the bundle

The delta is cumulative against the bundle, so applying it is idempotent and an
app that skipped earlier updates still ends up current. When the bundle is
refreshed with scripts/fetch-bundled-dictionary.ps1, the delta shrinks to zero.

Usage: build-dictionary-update.py <upstream-repo-dir> [--version VERSION]
"""
import argparse, glob, hashlib, json, lzma, os, shutil, subprocess, sys, tarfile, io
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
BUNDLE = REPO / "app/src/main/assets/bundled_dictionary"
OUT = REPO / "docs/dictionary-updates"
FORMAT = 1


def word_id(line: str):
    try:
        return (json.loads(line).get("Word") or {}).get("Id")
    except json.JSONDecodeError:
        return None


def line_digest(line: str) -> bytes:
    return hashlib.blake2b(line.encode("utf-8"), digest_size=16).digest()


def read_bundle():
    digests = {}
    for path in sorted(glob.glob(str(BUNDLE / "shinjikai_data/*.jsonl*"))):
        opener = lzma.open if path.endswith(".xz") else open
        with opener(path, "rt", encoding="utf-8") as f:
            for raw in f:
                line = raw.strip()
                if line:
                    wid = word_id(line)
                    if wid is not None:
                        digests[wid] = line_digest(line)
    return digests


def read_bundle_images():
    chunks = sorted(BUNDLE.glob("yomitan_images.part*.tar.xz"))
    names = set()
    if not chunks:
        return names
    cat = subprocess.Popen(["cat", *map(str, chunks)], stdout=subprocess.PIPE)
    with tarfile.open(fileobj=cat.stdout, mode="r|xz") as tar:
        for member in tar:
            if member.isfile():
                names.add(Path(member.name).name)
    cat.wait()
    return names


def recompress(src: Path, dst: Path):
    """Same settings as fetch-bundled-dictionary.ps1: max 1280px, quality 72, keep if smaller."""
    shutil.copyfile(src, dst)
    try:
        from PIL import Image, ImageOps
    except ImportError:
        return
    suffix = dst.suffix.lower()
    if suffix not in {".jpg", ".jpeg", ".png", ".webp"}:
        return
    buf = io.BytesIO()
    try:
        with Image.open(src) as im:
            im = ImageOps.exif_transpose(im)
            if max(im.size) > 1280:
                im.thumbnail((1280, 1280), Image.Resampling.LANCZOS)
            if suffix in {".jpg", ".jpeg"}:
                if im.mode not in ("RGB", "L"):
                    im = im.convert("RGB")
                im.save(buf, format="JPEG", quality=72, optimize=True, progressive=True, subsampling=2)
            elif suffix == ".webp":
                im.save(buf, format="WEBP", quality=72, method=6)
            else:
                im.save(buf, format="PNG", optimize=True, compress_level=9)
    except Exception as exc:  # keep the original bytes
        print(f"image recompress skipped for {src.name}: {exc}", file=sys.stderr)
        return
    if buf.tell() < src.stat().st_size:
        dst.write_bytes(buf.getvalue())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("upstream", type=Path)
    ap.add_argument("--version", help="update version (default: upstream commit time, UTC)")
    args = ap.parse_args()
    upstream = args.upstream.resolve()

    version = args.version or subprocess.run(
        ["git", "-C", str(upstream), "log", "-1", "--format=%cd", "--date=format-local:%Y%m%d%H%M"],
        capture_output=True, text=True, env={**os.environ, "TZ": "UTC"}, check=True,
    ).stdout.strip()

    bundle = read_bundle()
    print(f"bundled entries: {len(bundle)}")

    OUT.mkdir(parents=True, exist_ok=True)
    delta_path = OUT / "delta.jsonl.xz"
    tmp_delta = OUT / "delta.jsonl.xz.tmp"
    upstream_ids, new_ids, changed_ids = set(), [], []
    # A 4 MiB dictionary is enough for incremental updates and limits Android decoder memory.
    with lzma.open(tmp_delta, "wt", encoding="utf-8", preset=4) as out:
        for path in sorted(glob.glob(str(upstream / "shinjikai_data/*.jsonl"))):
            with open(path, encoding="utf-8") as f:
                for raw in f:
                    line = raw.strip()
                    if not line:
                        continue
                    wid = word_id(line)
                    if wid is None:
                        continue
                    upstream_ids.add(wid)
                    old = bundle.get(wid)
                    if old is None:
                        new_ids.append(wid)
                    elif old != line_digest(line):
                        changed_ids.append(wid)
                    else:
                        continue
                    out.write(line + "\n")
    os.replace(tmp_delta, delta_path)

    bundle_images = read_bundle_images()
    upstream_images = {p.name: p for p in (upstream / "yomitan_images").iterdir() if p.is_file()}
    new_images = sorted(set(upstream_images) - bundle_images)
    image_dir = OUT / "images"
    if image_dir.exists():
        shutil.rmtree(image_dir)
    image_dir.mkdir()
    images = []
    for name in new_images:
        dst = image_dir / name
        recompress(upstream_images[name], dst)
        images.append({"name": name, "size": dst.stat().st_size,
                       "sha256": hashlib.sha256(dst.read_bytes()).hexdigest()})

    data = delta_path.read_bytes()
    manifest = {
        "format": FORMAT,
        "version": int(version),
        "bundledEntryCount": len(bundle),
        "totalEntryCount": len(upstream_ids),
        "newEntryCount": len(new_ids),
        "changedEntryCount": len(changed_ids),
        "removedEntryIds": sorted(set(bundle) - upstream_ids),
        "delta": {"file": "delta.jsonl.xz", "size": len(data),
                  "sha256": hashlib.sha256(data).hexdigest(),
                  "entryCount": len(new_ids) + len(changed_ids)},
        "images": images,
    }
    (OUT / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"version {version}: {len(new_ids)} new, {len(changed_ids)} changed, "
          f"{len(manifest['removedEntryIds'])} removed, {len(images)} new images, delta {len(data)} bytes")


if __name__ == "__main__":
    main()
