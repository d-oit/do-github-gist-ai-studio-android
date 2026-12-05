#!/usr/bin/env python3
"""
Computes DORA (DevOps Research and Assessment) release metrics for d.o.Gist Hub
from Git commit history and GitHub Actions / Releases APIs.

Outputs a JSON snapshot (`build-logs/dora-metrics.json`) and optional Markdown
table for `$GITHUB_STEP_SUMMARY`. Never logs or prints tokens.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

WINDOW_DAYS = 30
SECONDS_PER_HOUR = 3600.0
WEEKS_IN_WINDOW = WINDOW_DAYS / 7.0


def parse_iso_timestamp(value: str | None) -> int | None:
    if not value:
        return None
    normalized = value.strip()
    if normalized.endswith("Z"):
        normalized = normalized[:-1] + "+00:00"
    try:
        return int(dt.datetime.fromisoformat(normalized).timestamp())
    except ValueError:
        return None


def classify_deployment_frequency(releases_30d: int) -> str:
    if releases_30d <= 0:
        return "LOW"
    per_day = releases_30d / float(WINDOW_DAYS)
    per_week = releases_30d / WEEKS_IN_WINDOW
    if per_day >= 1.0:
        return "ELITE"
    if per_week >= 1.0:
        return "HIGH"
    if releases_30d >= 1:
        return "MEDIUM"
    return "LOW"


def classify_lead_time(median_hours: float | None) -> str:
    if median_hours is None:
        return "NO_DATA"
    if median_hours <= 24.0:
        return "ELITE"
    if median_hours <= 168.0:
        return "HIGH"
    if median_hours <= 720.0:
        return "MEDIUM"
    return "LOW"


def classify_cfr(cfr_percent: float | None) -> str:
    if cfr_percent is None:
        return "NO_DATA"
    if cfr_percent <= 5.0:
        return "ELITE"
    if cfr_percent <= 10.0:
        return "HIGH"
    if cfr_percent <= 15.0:
        return "MEDIUM"
    return "LOW"


def classify_mttr(mttr_hours: float | None) -> str:
    if mttr_hours is None:
        return "NO_DATA"
    if mttr_hours <= 1.0:
        return "ELITE"
    if mttr_hours <= 24.0:
        return "HIGH"
    if mttr_hours <= 168.0:
        return "MEDIUM"
    return "LOW"


def compute_dora_metrics(
    release_timestamps: list[int],
    commit_timestamps: list[int],
    release_time_epoch: int,
    workflow_runs: list[dict[str, Any]],
) -> dict[str, Any]:
    cutoff = release_time_epoch - (WINDOW_DAYS * 86400)
    recent_releases = [ts for ts in release_timestamps if cutoff <= ts <= release_time_epoch]
    releases_30d = len(recent_releases)
    deployments_per_week = round(releases_30d / WEEKS_IN_WINDOW, 2)

    valid_commits = sorted(
        ts for ts in commit_timestamps if 0 < ts <= release_time_epoch
    )
    lead_hours = [(release_time_epoch - ts) / SECONDS_PER_HOUR for ts in valid_commits]
    if lead_hours:
        mid = len(lead_hours) // 2
        if len(lead_hours) % 2 == 1:
            median_lead = round(lead_hours[mid], 2)
        else:
            median_lead = round((lead_hours[mid - 1] + lead_hours[mid]) / 2.0, 2)
        mean_lead = round(sum(lead_hours) / len(lead_hours), 2)
    else:
        median_lead = None
        mean_lead = None

    completed = []
    for run in workflow_runs:
        conclusion = (run.get("conclusion") or "").lower()
        created = parse_iso_timestamp(run.get("created_at"))
        updated = parse_iso_timestamp(run.get("updated_at")) or created
        if created is None or updated is None:
            continue
        if created < cutoff:
            continue
        if conclusion in ("success", "failure"):
            completed.append((created, updated, conclusion))
    completed.sort(key=lambda item: item[0])

    total_runs = len(completed)
    failed_runs = sum(1 for _, _, c in completed if c == "failure")
    cfr_percent = round((failed_runs / total_runs) * 100.0, 2) if total_runs > 0 else None

    recoveries: list[float] = []
    failure_start: int | None = None
    for _, updated, conclusion in completed:
        if conclusion == "failure":
            if failure_start is None:
                failure_start = updated
        elif conclusion == "success" and failure_start is not None:
            if updated >= failure_start:
                recoveries.append((updated - failure_start) / SECONDS_PER_HOUR)
                failure_start = None

    mttr_hours = round(sum(recoveries) / len(recoveries), 2) if recoveries else None

    return {
        "window_days": WINDOW_DAYS,
        "generated_at_utc": dt.datetime.fromtimestamp(
            release_time_epoch, tz=dt.timezone.utc
        ).isoformat(),
        "deployment_frequency": {
            "releases_30d": releases_30d,
            "deployments_per_week": deployments_per_week,
            "tier": classify_deployment_frequency(releases_30d),
        },
        "lead_time_for_changes": {
            "commits_analyzed": len(lead_hours),
            "median_hours": median_lead,
            "mean_hours": mean_lead,
            "tier": classify_lead_time(median_lead),
        },
        "change_failure_rate": {
            "total_completed_runs": total_runs,
            "failed_runs": failed_runs,
            "rate_percent": cfr_percent,
            "tier": classify_cfr(cfr_percent),
        },
        "time_to_restore_service": {
            "recovery_events": len(recoveries),
            "mttr_hours": mttr_hours,
            "tier": classify_mttr(mttr_hours),
        },
    }


def github_get_json(url: str, token: str | None) -> Any:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "dogisthub-dora-metrics",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))


def collect_git_commits_since_previous_tag(current_tag: str) -> list[int]:
    try:
        tags_raw = subprocess.check_output(
            ["git", "tag", "--sort=-creatordate", "--list", "v*"],
            stderr=subprocess.DEVNULL,
            text=True,
        ).splitlines()
        previous_tag = next((t for t in tags_raw if t and t != current_tag), None)
        rev_range = f"{previous_tag}..HEAD" if previous_tag else "HEAD~20..HEAD"
        out = subprocess.check_output(
            ["git", "log", rev_range, "--format=%ct"],
            stderr=subprocess.DEVNULL,
            text=True,
        )
        return [int(line.strip()) for line in out.splitlines() if line.strip().isdigit()]
    except (subprocess.SubprocessError, OSError):
        return []


def collect_local_tag_timestamps() -> list[int]:
    try:
        out = subprocess.check_output(
            ["git", "for-each-ref", "--format=%(creatordate:unix)", "refs/tags/v*"],
            stderr=subprocess.DEVNULL,
            text=True,
        )
        return [int(line.strip()) for line in out.splitlines() if line.strip().isdigit()]
    except (subprocess.SubprocessError, OSError):
        return []


def render_markdown(snapshot: dict[str, Any], tag: str, dry_run: bool) -> str:
    df = snapshot["deployment_frequency"]
    lt = snapshot["lead_time_for_changes"]
    cfr = snapshot["change_failure_rate"]
    mttr = snapshot["time_to_restore_service"]

    lt_val = f"{lt['median_hours']}h median ({lt['commits_analyzed']} commits)" if lt["median_hours"] is not None else "N/A"
    cfr_val = f"{cfr['rate_percent']}% ({cfr['failed_runs']}/{cfr['total_completed_runs']})" if cfr["rate_percent"] is not None else "N/A"
    mttr_val = f"{mttr['mttr_hours']}h ({mttr['recovery_events']} recoveries)" if mttr["mttr_hours"] is not None else "N/A"

    mode = "Dry Run" if dry_run else "Production"
    lines = [
        f"### DORA Metrics Snapshot (`{tag}` · {mode})",
        "| Metric | Value | DORA Tier |",
        "| :--- | :--- | :---: |",
        f"| **Deployment Frequency (30d)** | {df['releases_30d']} releases ({df['deployments_per_week']}/week) | `{df['tier']}` |",
        f"| **Lead Time for Changes** | {lt_val} | `{lt['tier']}` |",
        f"| **Change Failure Rate (30d)** | {cfr_val} | `{cfr['tier']}` |",
        f"| **Time to Restore Service** | {mttr_val} | `{mttr['tier']}` |",
    ]
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Compute DORA metrics for Android releases.")
    parser.add_argument("--tag", required=True, help="Current release tag (e.g. v1.2.0)")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", ""), help="owner/repo")
    parser.add_argument("--workflow-file", default="release.yml", help="Release workflow filename")
    parser.add_argument("--dry-run", default="true", help="Whether this run is a dry run")
    parser.add_argument("--json-out", default="build-logs/dora-metrics.json", help="Output JSON path")
    parser.add_argument("--markdown-out", default="", help="Optional Markdown summary append path")
    args = parser.parse_args(argv)

    now_epoch = int(dt.datetime.now(tz=dt.timezone.utc).timestamp())
    dry_run = str(args.dry_run).lower() == "true"
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")

    release_timestamps = collect_local_tag_timestamps()
    workflow_runs: list[dict[str, Any]] = []

    if args.repo and token:
        api_base = f"https://api.github.com/repos/{args.repo}"
        try:
            releases_data = github_get_json(f"{api_base}/releases?per_page=100", token)
            if isinstance(releases_data, list):
                api_releases = [
                    ts
                    for rel in releases_data
                    if not rel.get("draft", False)
                    for ts in [parse_iso_timestamp(rel.get("published_at") or rel.get("created_at"))]
                    if ts is not None
                ]
                if api_releases:
                    release_timestamps = api_releases
        except (urllib.error.URLError, json.JSONDecodeError, TimeoutError):
            pass

        try:
            runs_data = github_get_json(
                f"{api_base}/actions/workflows/{args.workflow_file}/runs?per_page=100",
                token,
            )
            if isinstance(runs_data, dict):
                workflow_runs = runs_data.get("workflow_runs", []) or []
        except (urllib.error.URLError, json.JSONDecodeError, TimeoutError):
            pass

    if not dry_run and now_epoch not in release_timestamps:
        release_timestamps.append(now_epoch)

    commits = collect_git_commits_since_previous_tag(args.tag)
    snapshot = compute_dora_metrics(release_timestamps, commits, now_epoch, workflow_runs)
    snapshot["tag"] = args.tag
    snapshot["dry_run"] = dry_run

    out_path = Path(args.json_out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(json.dumps(snapshot, indent=2) + "\n", encoding="utf-8")

    md = render_markdown(snapshot, args.tag, dry_run)
    if args.markdown_out:
        md_path = Path(args.markdown_out)
        md_path.parent.mkdir(parents=True, exist_ok=True)
        with md_path.open("a", encoding="utf-8") as fh:
            fh.write("\n" + md)
    else:
        sys.stdout.write(md)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
