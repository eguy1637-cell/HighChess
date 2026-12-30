#!/usr/bin/env python3
"""Собирает официальные моды HighChess из mods-src/ в пакеты .hcmod и каталог Mod Store.

Запуск из корня репозитория:
    python3 tools/build_mods.py

Результат:
    app/src/main/assets/store/catalog.json и packages/*.hcmod  (офлайн-каталог в APK)
    store/catalog.json и packages/*.hcmod                        (каталог для хостинга/raw GitHub)
    highchess-mod-store/... не затрагивается; сайт магазина берёт файлы из store/.
"""
import hashlib
import json
import os
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "mods-src"
ZIP_DATE = (2026, 1, 1, 0, 0, 0)


def iter_mod_files(mod_dir: Path):
    for path in sorted(mod_dir.rglob("*")):
        if not path.is_file():
            continue
        rel = path.relative_to(mod_dir).as_posix()
        if rel == "store-meta.json":
            continue
        if rel == "manifest.json" or rel in ("README.md", "LICENSE", "CHANGELOG.md"):
            yield path, rel
        elif any(rel.startswith(prefix) for prefix in ("scripts/", "assets/", "config/", "localization/")):
            yield path, rel


def build_package(mod_dir: Path, out_file: Path) -> bytes:
    out_file.parent.mkdir(parents=True, exist_ok=True)
    tmp = out_file.with_suffix(".hcmod.tmp")
    files = list(iter_mod_files(mod_dir))
    # manifest.json первым, остальные — в стабильном порядке
    files.sort(key=lambda item: (item[1] != "manifest.json", item[1]))
    with zipfile.ZipFile(tmp, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for path, rel in files:
            info = zipfile.ZipInfo(rel, ZIP_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, path.read_bytes())
    tmp.replace(out_file)
    return out_file.read_bytes()


def main() -> int:
    if not SRC.is_dir():
        print("Нет каталога mods-src", file=sys.stderr)
        return 1
    catalog_mods = []
    out_dirs = [
        ROOT / "app/src/main/assets/store",
        ROOT / "store",
    ]
    for out_dir in out_dirs:
        (out_dir / "packages").mkdir(parents=True, exist_ok=True)
    for mod_dir in sorted(p for p in SRC.iterdir() if p.is_dir()):
        manifest = json.loads((mod_dir / "manifest.json").read_text(encoding="utf-8"))
        meta_path = mod_dir / "store-meta.json"
        meta = json.loads(meta_path.read_text(encoding="utf-8")) if meta_path.is_file() else {}
        mod_id = manifest["id"]
        version = manifest["version"]
        filename = f"{mod_id}-{version}.hcmod"
        for out_dir in out_dirs:
            data = build_package(mod_dir, out_dir / "packages" / filename)
        sha = hashlib.sha256(data).hexdigest()
        catalog_mods.append({
            "id": mod_id,
            "name": manifest["name"],
            "version": version,
            "type": manifest["type"],
            "author": manifest.get("author", ""),
            "license": manifest.get("license", ""),
            "apiVersion": manifest.get("apiVersion", 2),
            "minHighChessVersion": manifest.get("minHighChessVersion", ""),
            "description": manifest.get("description", ""),
            "summary": meta.get("summary", manifest.get("description", "")),
            "permissions": manifest.get("permissions", []),
            "dependencies": [d if isinstance(d, str) else d.get("id", "") for d in manifest.get("dependencies", [])],
            "file": f"packages/{filename}",
            "sha256": sha,
            "size": len(data),
            "homepage": meta.get("homepage", manifest.get("homepage", "")),
        })
        print(f"{mod_id} {version}: {len(data)} bytes, sha256={sha[:12]}…")
    catalog_mods.sort(key=lambda m: (m["name"].lower(), m["id"]))
    catalog = {
        "schema": 1,
        "store": "HighChess Mod Store",
        "updated": "2026-12-30",
        "mods": catalog_mods,
    }
    text = json.dumps(catalog, ensure_ascii=False, indent=2) + "\n"
    for out_dir in out_dirs:
        (out_dir / "catalog.json").write_text(text, encoding="utf-8")
    print(f"Каталог: {len(catalog_mods)} модов -> app/src/main/assets/store/ и store/")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
