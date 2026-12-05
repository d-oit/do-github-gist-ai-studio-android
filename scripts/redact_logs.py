#!/usr/bin/env python3
"""
Scrubs sensitive credentials/tokens from build logs and generates a structured
`release-manifest.json` observability record prior to CI artifact upload.
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import re
from pathlib import Path
from typing import Any

REDACTION_RULES: list[tuple[re.Pattern[str], str]] = [
    (re.compile(r"github_pat_[A-Za-z0-9_]+"), "[REDACTED_PAT]"),
    (re.compile(r"(ghp_|gho_|ghu_|ghs_|ghr_)[A-Za-z0-9]{20,}"), "[REDACTED_PAT]"),
    (re.compile(r"(?i)(Authorization:\s*Bearer\s+)[A-Za-z0-9._-]+"), r"\1[REDACTED]"),
    (re.compile(r"(?i)AIzaSy[A-Za-z0-9_-]{30,}"), "[REDACTED_GEMINI_KEY]"),
    (
        re.compile(
            r"(?i)(RELEASE_STORE_PASSWORD|RELEASE_KEY_PASSWORD|RELEASE_KEY_ALIAS|"
            r"RELEASE_STORE_FILE_BASE64|CODACY_PROJECT_TOKEN|GITHUB_TOKEN|GH_TOKEN)"
            r"(\s*[=:]\s*)(\S+)"
        ),
        r"\1\2[REDACTED]",
    ),
]


def redact_text(text: str) -> str:
    result = text
    for pattern, replacement in REDACTION_RULES:
        result = pattern.sub(replacement, result)
    return result


def scrub_log_directory(log_dir: Path) -> list[str]:
    scrubbed: list[str] = []
    if not log_dir.exists():
        return scrubbed
    for path in sorted(log_dir.rglob("*.log")):
        original = path.read_text(encoding="utf-8", errors="replace")
        sanitized = redact_text(original)
        if sanitized != original:
            path.write_text(sanitized, encoding="utf-8")
        scrubbed.append(path.name)
    return scrubbed


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build_release_manifest(
    version_tag: str,
    version_name: str,
    version_code: int,
    dry_run: bool,
    prerelease: bool,
    dist_dir: Path,
    log_dir: Path,
    dora_json: Path,
) -> dict[str, Any]:
    artifacts: dict[str, dict[str, Any]] = {}
    if dist_dir.exists():
        for artifact in sorted(dist_dir.iterdir()):
            if artifact.is_file() and not artifact.name.endswith(".sha256"):
                artifacts[artifact.name] = {
                    "size_bytes": artifact.stat().st_size,
                    "sha256": sha256_file(artifact),
                }

    dora_snapshot: dict[str, Any] | None = None
    if dora_json.exists():
        try:
            dora_snapshot = json.loads(dora_json.read_text(encoding="utf-8"))
        except json.JSONDecodeError:
            dora_snapshot = None

    return {
        "schema_version": 1,
        "generated_at_utc": dt.datetime.now(tz=dt.timezone.utc).isoformat(),
        "version_tag": version_tag,
        "version_name": version_name,
        "version_code": version_code,
        "dry_run": dry_run,
        "prerelease": prerelease,
        "git_sha": os.environ.get("GITHUB_SHA", ""),
        "git_ref": os.environ.get("GITHUB_REF", ""),
        "workflow_run_id": os.environ.get("GITHUB_RUN_ID", ""),
        "workflow_run_number": os.environ.get("GITHUB_RUN_NUMBER", ""),
        "logs": sorted(p.name for p in log_dir.glob("*.log")) if log_dir.exists() else [],
        "artifacts": artifacts,
        "dora_metrics": dora_snapshot,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Scrub CI logs and write release-manifest.json.")
    parser.add_argument("--log-dir", default="build-logs", help="Directory containing *.log files")
    parser.add_argument("--dist-dir", default="release-dist", help="Staged release artifacts dir")
    parser.add_argument("--tag", default="", help="Semantic release tag")
    parser.add_argument("--version-name", default="", help="Android versionName")
    parser.add_argument("--version-code", type=int, default=0, help="Android versionCode")
    parser.add_argument("--dry-run", default="true", help="Dry run flag")
    parser.add_argument("--prerelease", default="false", help="Prerelease flag")
    parser.add_argument("--write-manifest", action="store_true", help="Also emit release-manifest.json")
    args = parser.parse_args(argv)

    log_dir = Path(args.log_dir)
    scrub_log_directory(log_dir)

    if args.write_manifest:
        log_dir.mkdir(parents=True, exist_ok=True)
        manifest = build_release_manifest(
            version_tag=args.tag,
            version_name=args.version_name,
            version_code=args.version_code,
            dry_run=str(args.dry_run).lower() == "true",
            prerelease=str(args.prerelease).lower() == "true",
            dist_dir=Path(args.dist_dir),
            log_dir=log_dir,
            dora_json=log_dir / "dora-metrics.json",
        )
        (log_dir / "release-manifest.json").write_text(
            json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
