#!/usr/bin/env bash
set -euo pipefail
PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$PROJECT_DIR"
python3 - <<'PY'
from os import walk
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZIP_DEFLATED, ZipFile

project_files = ("README.md", ".gitignore", ".env.example")
source_folders = ("frontend", "backend", "database", "docs", "scripts")
ignored_folders = {"node_modules", "dist", "target", "data", ".git", ".idea", ".vscode"}
generated_frontend = Path("backend/src/main/resources/public")

output = Path("artifacts/campus-venue-source.zip")
output.parent.mkdir(exist_ok=True)
with NamedTemporaryFile(dir=output.parent, suffix=".zip", delete=False) as buffer:
    temporary = Path(buffer.name)

try:
    with ZipFile(temporary, "w", ZIP_DEFLATED) as archive:
        for name in project_files:
            archive.write(name)
        for folder in source_folders:
            for current, subfolders, files in walk(folder):
                parent = Path(current)
                subfolders[:] = sorted(
                    subfolder for subfolder in subfolders
                    if subfolder not in ignored_folders and parent / subfolder != generated_frontend
                )
                for name in sorted(files):
                    file = parent / name
                    if name in {".DS_Store", ".env"} or name.startswith(".env."):
                        continue
                    if file.suffix in {".log", ".jar", ".class"}:
                        continue
                    archive.write(file, file.as_posix())
    temporary.replace(output)
finally:
    temporary.unlink(missing_ok=True)

print(f"已生成：{output.resolve()}")
PY
