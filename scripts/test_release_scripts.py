#!/usr/bin/env python3
"""Stdlib unittest suite verifying scripts/dora_metrics.py and scripts/redact_logs.py."""

from __future__ import annotations

import datetime as dt
import json
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import dora_metrics  # noqa: E402
import redact_logs  # noqa: E402


class DoraMetricsScriptTest(unittest.TestCase):
    def test_parse_iso_timestamp_handles_z_and_invalid(self) -> None:
        epoch = dora_metrics.parse_iso_timestamp("2026-12-05T12:00:00Z")
        self.assertIsNotNone(epoch)
        self.assertEqual(
            epoch,
            int(dt.datetime(2026, 12, 5, 12, 0, 0, tzinfo=dt.timezone.utc).timestamp()),
        )
        self.assertIsNone(dora_metrics.parse_iso_timestamp(None))
        self.assertIsNone(dora_metrics.parse_iso_timestamp("not-a-timestamp"))

    def test_compute_dora_metrics_and_render_markdown(self) -> None:
        now = 1_765_000_000
        releases = [now - (i * 86_400) for i in range(5)]
        commits = [now - 3_600, now - 7_200, now - 10_800]

        def iso(ts: int) -> str:
            return dt.datetime.fromtimestamp(ts, tz=dt.timezone.utc).isoformat().replace("+00:00", "Z")

        runs = [
            {"conclusion": "cancelled", "created_at": iso(now - 20_000), "updated_at": iso(now - 19_500)},
            {"conclusion": "failure", "created_at": iso(now - 10_000), "updated_at": iso(now - 9_000)},
            {"conclusion": "success", "created_at": iso(now - 8_000), "updated_at": iso(now - 7_200)},
            {"conclusion": "success", "created_at": iso(now - 6_000), "updated_at": iso(now - 5_500)},
        ]

        snapshot = dora_metrics.compute_dora_metrics(releases, commits, now, runs)
        self.assertEqual(snapshot["deployment_frequency"]["releases_30d"], 5)
        self.assertEqual(snapshot["deployment_frequency"]["tier"], "HIGH")
        self.assertEqual(snapshot["lead_time_for_changes"]["median_hours"], 2.0)
        self.assertEqual(snapshot["lead_time_for_changes"]["tier"], "ELITE")
        self.assertEqual(snapshot["change_failure_rate"]["total_completed_runs"], 3)
        self.assertEqual(snapshot["change_failure_rate"]["failed_runs"], 1)
        self.assertEqual(snapshot["time_to_restore_service"]["recovery_events"], 1)
        self.assertEqual(snapshot["time_to_restore_service"]["mttr_hours"], 0.5)
        self.assertEqual(snapshot["time_to_restore_service"]["tier"], "ELITE")

        markdown = dora_metrics.render_markdown(snapshot, "v1.2.0", dry_run=True)
        self.assertIn("DORA Metrics Snapshot (`v1.2.0` · Dry Run)", markdown)
        self.assertIn("| **Deployment Frequency (30d)** |", markdown)
        self.assertIn("`ELITE`", markdown)

    def test_cli_writes_json_and_appends_markdown(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            json_out = tmp_path / "build-logs" / "dora-metrics.json"
            md_out = tmp_path / "summary.md"
            md_out.write_text("# Header\n", encoding="utf-8")

            rc = dora_metrics.main(
                [
                    "--tag",
                    "v1.2.3",
                    "--repo",
                    "",
                    "--dry-run",
                    "true",
                    "--json-out",
                    str(json_out),
                    "--markdown-out",
                    str(md_out),
                ]
            )
            self.assertEqual(rc, 0)
            payload = json.loads(json_out.read_text(encoding="utf-8"))
            self.assertEqual(payload["tag"], "v1.2.3")
            self.assertTrue(payload["dry_run"])
            md_text = md_out.read_text(encoding="utf-8")
            self.assertIn("# Header", md_text)
            self.assertIn("DORA Metrics Snapshot (`v1.2.3` · Dry Run)", md_text)


class RedactLogsScriptTest(unittest.TestCase):
    def test_redact_text_scrubs_tokens_and_keys(self) -> None:
        raw = "\n".join(
            [
                "pat=github_pat_11ABCDEFGHJKLMNPQRSTUV_0123456789abcdef",
                "legacy=ghp_1234567890abcdefghij1234567890",
                "Authorization: Bearer super_secret.jwt.token_value",
                "gemini=AIzaSyDummyExampleKey1234567890abcdefghij",
                "RELEASE_STORE_PASSWORD=my-store-pass",
                "RELEASE_KEY_PASSWORD: my-key-pass",
                "CODACY_PROJECT_TOKEN=codacy_secret_token",
                "safe line untouched",
            ]
        )
        redacted = redact_logs.redact_text(raw)
        self.assertNotIn("github_pat_11", redacted)
        self.assertNotIn("ghp_123456", redacted)
        self.assertNotIn("super_secret.jwt.token_value", redacted)
        self.assertNotIn("AIzaSyDummy", redacted)
        self.assertNotIn("my-store-pass", redacted)
        self.assertNotIn("my-key-pass", redacted)
        self.assertNotIn("codacy_secret_token", redacted)
        self.assertIn("[REDACTED_PAT]", redacted)
        self.assertIn("[REDACTED_GEMINI_KEY]", redacted)
        self.assertIn("safe line untouched", redacted)

    def test_cli_scrubs_logs_and_writes_manifest(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            log_dir = tmp_path / "build-logs"
            dist_dir = tmp_path / "release-dist"
            log_dir.mkdir()
            dist_dir.mkdir()

            log_file = log_dir / "release-build.log"
            log_file.write_text("Authorization: Bearer secret_token_12345\n", encoding="utf-8")

            apk_file = dist_dir / "d-o-gist-hub-v1.2.3.apk"
            apk_file.write_bytes(b"apk-binary-content")
            (dist_dir / "d-o-gist-hub-v1.2.3.apk.sha256").write_text("abc\n", encoding="utf-8")

            (log_dir / "dora-metrics.json").write_text(
                json.dumps({"deployment_frequency": {"tier": "HIGH"}}), encoding="utf-8"
            )

            rc = redact_logs.main(
                [
                    "--log-dir",
                    str(log_dir),
                    "--dist-dir",
                    str(dist_dir),
                    "--tag",
                    "v1.2.3",
                    "--version-name",
                    "1.2.3",
                    "--version-code",
                    "10203",
                    "--dry-run",
                    "false",
                    "--prerelease",
                    "false",
                    "--write-manifest",
                ]
            )
            self.assertEqual(rc, 0)
            self.assertNotIn("secret_token_12345", log_file.read_text(encoding="utf-8"))

            manifest = json.loads((log_dir / "release-manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(manifest["version_tag"], "v1.2.3")
            self.assertEqual(manifest["version_code"], 10203)
            self.assertFalse(manifest["dry_run"])
            self.assertEqual(manifest["logs"], ["release-build.log"])
            self.assertIn("d-o-gist-hub-v1.2.3.apk", manifest["artifacts"])
            self.assertNotIn("d-o-gist-hub-v1.2.3.apk.sha256", manifest["artifacts"])
            self.assertEqual(manifest["dora_metrics"]["deployment_frequency"]["tier"], "HIGH")


if __name__ == "__main__":
    unittest.main()
