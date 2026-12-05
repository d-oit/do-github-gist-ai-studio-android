# Changelog

All notable changes to **d.o.Gist Hub** are documented in this file following [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Three-stage gated production release workflow (`.github/workflows/release.yml`) with semantic version validation, static checks, Tier-1 Robolectric E2E + Roborazzi verification, and `production` GitHub Environment approval.
- Automated DORA delivery metrics (`scripts/dora_metrics.py`, `DoraMetricsCalculator.kt`) reporting Deployment Frequency, Lead Time for Changes, Change Failure Rate, and Time to Restore Service.
- Secret-scrubbed build log retention (`scripts/redact_logs.py`), `release-manifest.json` observability records, `apksigner` / `jarsigner` binary verification, R8 `mapping.txt` preservation, and SLSA build provenance attestation.
- In-app `ConfigVersionInfoCard` displaying `BuildConfig.VERSION_NAME`, `VERSION_CODE`, and `BUILD_TYPE`.
- `android-release-ops` Agent Skill (`.agents/skills/android-release-ops/SKILL.md`) and full release runbook (`docs/RELEASE_WORKFLOW.md`).

## [0.1.0] - 2026-12-05

### Added
- Offline-first GitHub Gist client with Room SQLite cache, FTS4 full-text search, WorkManager periodic sync, ETag conditional caching, multi-file markdown editor, revision diff viewer, offline comments, JSON backup import/export, and Firebase AI Logic + local heuristic code assistant.
