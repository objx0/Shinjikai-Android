#!/usr/bin/env python3
"""After :app:assembleDebug, compare every source ID to the actual packaged dictionary."""

import argparse
import gzip
import hashlib
import json
import lzma
import shutil
import sqlite3
import tarfile
import tempfile
import zipfile
from contextlib import closing
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / "app/src/main/assets/bundled_dictionary/shinjikai_data"
PREFIX = "assets/bundled_dictionary/"


def source_words():
    words = {}
    skipped = []
    for path in sorted(RAW.glob("data_*.jsonl*")):
        opener = {".xz": lzma.open, ".gz": gzip.open}.get(path.suffix, open)
        with opener(path, "rb") as stream:
            for line in stream:
                if not line.strip():
                    continue
                word = json.loads(line)["Word"]
                wid = word["Id"]
                kana = word["Kana"].strip()
                writings = word.get("Writings") or []
                text = writings[0]["Text"].strip() if writings else ""
                if not (text or kana) and not word.get("Meanings"):
                    skipped.append(wid)
                    continue
                if not wid or wid in words:
                    raise ValueError(f"Invalid or duplicate word ID {wid}")
                words[wid] = (text or kana, kana or text)
    if not words:
        raise ValueError(f"No source words in {RAW}")
    print(f"{len(words):,} words, empty records {skipped}", flush=True)
    return words


def check_ids(name, expected, actual):
    ids = set(actual)
    if expected != ids or len(ids) != len(actual):
        raise ValueError(
            f"{name} has {len(actual) - len(ids)} duplicates, missing "
            f"{sorted(expected - ids)[:10]}, extra {sorted(ids - expected)[:10]}"
        )


def records(apk, folder, size=128):
    seen = set()
    for name in apk.namelist():
        if not name.startswith(PREFIX + folder + "/") or not name.endswith(".xz"):
            continue
        with apk.open(name) as asset, lzma.open(asset) as raw:
            for line in raw:
                key, data = line.split(b"\t", 1)
                wid = int(key)
                if wid in seen or name != f"{PREFIX}{folder}/{wid // size}.xz":
                    raise ValueError(f"Duplicate or misplaced record {wid} in {name}")
                seen.add(wid)
                yield wid, json.loads(data)


def verify_feed():
    feed = ROOT / "docs/dictionary-updates"
    manifest = json.loads((feed / "manifest.json").read_text())
    delta = manifest["delta"]
    files = [(feed / delta["file"], delta)]
    files.extend((feed / "images" / item["name"], item) for item in manifest["images"])
    for path, info in files:
        data = path.read_bytes()
        if len(data) != info["size"] or hashlib.sha256(data).hexdigest() != info["sha256"]:
            raise ValueError(f"Update manifest size or checksum mismatch for {path}")
    print(f"Verified the update and its {len(files) - 1} images", flush=True)


def verify_pictures(apk):
    """Reassemble the original split stream and check every name, including aliases."""
    if any(name.startswith(PREFIX + "yomitan_images.part") for name in apk.namelist()):
        raise ValueError("The image archive was also packaged")
    aliases = dict(line.split("\t") for line in apk.read(PREFIX + "pictures.tsv").decode().splitlines())
    stored = {name.removeprefix(PREFIX + "pictures/") for name in apk.namelist()
              if name.startswith(PREFIX + "pictures/") and not name.endswith("/")}
    if not stored or set(aliases.values()) != stored:
        raise ValueError("Missing or unreferenced pictures in APK")
    parts = sorted(RAW.parent.glob("yomitan_images.part*.tar.xz"))
    seen = set()
    with tempfile.TemporaryFile() as archive:
        for chunk in parts:
            with chunk.open("rb") as source:
                shutil.copyfileobj(source, archive)
        archive.seek(0)
        with tarfile.open(fileobj=archive, mode="r|xz", bufsize=256 * 1024) as tar:
            for item in tar:
                if not item.isfile():
                    continue
                name = Path(item.name).name
                if name in seen or apk.read(PREFIX + "pictures/" + aliases[name]) != tar.extractfile(item).read():
                    raise ValueError(f"Missing or changed image {name}")
                seen.add(name)
    if seen != aliases.keys():
        raise ValueError("Unexpected image aliases")
    print(f"Verified {len(seen):,} image references and {len(stored):,} distinct files", flush=True)


def verify(apk, words, target):
    verify_pictures(apk)
    if any(name.startswith(PREFIX + "shinjikai_data/") for name in apk.namelist()):
        raise ValueError("Duplicate dictionary sources in APK")
    with apk.open(PREFIX + "index.db.gzip") as asset, gzip.open(asset) as raw, target.open("wb") as out:
        shutil.copyfileobj(raw, out)
    with closing(sqlite3.connect(target)) as db:
        if db.execute("PRAGMA quick_check").fetchall() != [("ok",)]:
            raise ValueError("SQLite quick_check failed")
        db.execute("INSERT INTO yomitan_terms_fts(yomitan_terms_fts) VALUES('integrity-check')")
        meta = dict(db.execute("SELECT key, value FROM yomitan_meta"))
        if meta["bundled_dictionary_signature"] != apk.read(PREFIX + "signature.txt").decode():
            raise ValueError("Install signature mismatch")
        for table, key in (("yomitan_terms", "id"), ("yomitan_headwords", "termId"),
                           ("yomitan_terms_fts", "rowid")):
            check_ids(table, words.keys(), [r[0] for r in db.execute(f"SELECT {key} FROM {table}")])
        for wid, text, kana in db.execute("SELECT id, expression, reading FROM yomitan_terms"):
            if words[wid] != (text, kana):
                raise ValueError(f"Headword mismatch for {wid}")
    words_by_ref = {key: ref["Id"] for key, ref in records(apk, "refs")}
    examples = {key: row["Id"] for key, row in records(apk, "sentences")}
    kanjis = {key: row["Character"] for key, row in records(apk, "kanjis")}
    pages = []
    for wid, page in records(apk, "details", 256):
        if page["Word"]["Id"] != wid:
            raise ValueError(f"Wrong page for {wid}")
        if not all(key in words_by_ref for key in page["SimilarWords"] + page["Homophones"]):
            raise ValueError(f"Missing word reference for {wid}")
        if not all(key in examples for key in page["SentenceSearch"] + list(page["SentenceMap"].values())):
            raise ValueError(f"Missing sentence for {wid}")
        if not all(key in kanjis for key in page["Kanjis"]):
            raise ValueError(f"Missing kanji for {wid}")
        pages.append(wid)
    check_ids("detail pages", words.keys(), pages)
    print(f"Verified {len(pages):,} headwords, full-text index entries and detail pages")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="?", type=Path, default=ROOT / "app/build/outputs/apk/debug/app-debug.apk")
    args = parser.parse_args()
    verify_feed()
    with zipfile.ZipFile(args.apk) as package, tempfile.TemporaryDirectory() as tmp:
        verify(package, source_words(), Path(tmp) / "index.db")
