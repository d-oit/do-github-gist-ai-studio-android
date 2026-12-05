---
name: android-release-ops
description: Governs production Android release operations, Semantic Versioning, DORA delivery metrics, secret-scrubbed CI logs, binary signing verification, and SLSA build provenance for d.o.Gist Hub. Use this skill when modifying .github/workflows/release.yml, computing versionCode/versionName, updating CHANGELOG.md, calculating DORA metrics, scrubbing CI logs, or running pre-release verification gates.
license: Apache-2.0
metadata:
  project: "d.o.Gist Hub"
  domain: "Release Engineering & DORA Observability"
---

# Android Production Release Ops Skill

This skill defines the standard operating procedures and invariants for cutting, verifying, observing, and maintaining production Android releases in **d.o.Gist Hub**.

For detailed formulas, DORA tier thresholds, and `versionCode` derivation math, see [the DORA & Versioning reference](references/dora-and-versioning.md).

---

## 1. Semantic Versioning & Artifact Naming

* **Tag Convention**: All release tags must match `^v([0-9]+)\.([0-9]+)\.([0-9]+)(-[0-9A-Za-z.-]+)?$` (e.g., `v1.2.0`, `v1.2.0-rc.1`).
* **Monotonic `versionCode`**: Derived in both Kotlin (`ReleaseVersionParser.kt`) and CI (`release.yml`, `./harness.sh version`):
  - `versionCode = major * 10_000 + minor * 100 + patch` (bounds: `minor <= 99`, `patch <= 99`; fallback to CI `github.run_number` when `0.0.0-*`).
  - Passed into Gradle via `RELEASE_VERSION_NAME` and `RELEASE_VERSION_CODE` (`gradle.properties` / `-P` / env vars).
* **Changelog & In-App Parity**:
  - Update `/CHANGELOG.md` under `[Unreleased]` before tagging.
  - `ConfigScreen.kt` renders `ConfigVersionInfoCard` displaying `BuildConfig.VERSION_NAME`, `BuildConfig.VERSION_CODE`, and `BuildConfig.BUILD_TYPE`.
* **Versioned Distribution Filenames**:
  - `d-o-gist-hub-${VTAG}.apk` + `.sha256`
  - `d-o-gist-hub-${VTAG}.aab` + `.sha256`
  - `d-o-gist-hub-${VTAG}-mapping.txt` + `.sha256` (R8 mapping file retained for deobfuscation)

---

## 2. Three-Stage Gated Release Pipeline (`.github/workflows/release.yml`)

1. **`preflight-and-static`**:
   - Validates tag format and computes `version_name`, `version_code`, `dry_run`, and `prerelease`.
   - Runs `./harness.sh wrapper-check`, `spotlessCheck`, `detekt`, `:app:lintDebug`, and `:app:lintVitalRelease`.
2. **`e2e-and-verify`**:
   - Runs Python release script unit tests (`python3 -m unittest discover -s scripts -p "test_*.py" -v`).
   - Executes `:app:testDebugUnitTest` (Tier-1 `*E2ETest` + Tier-2/3 tests), `:app:verifyRoborazziDebug`, and `:app:jacocoTestReportDebug`.
   - Parses JUnit XML files to append a Tier-1 vs. Tier-2/3 summary table to `$GITHUB_STEP_SUMMARY`.
3. **`release` (`environment: production`)**:
   - Protected by GitHub Environment Required Reviewers; `concurrency.cancel-in-progress: false` prevents aborting an active release.
   - Decodes `RELEASE_STORE_FILE_BASE64` into `${{ runner.temp }}/release.keystore` (`chmod 600`) and deletes it unconditionally via `if: always()`.
   - Builds R8-minified APK and AAB (`isMinifyEnabled = true`, `isShrinkResources = true`).
   - Verifies signatures with `apksigner verify --verbose --print-certs` and `jarsigner -verify -verbose`.
   - Computes DORA metrics (`scripts/dora_metrics.py`) and scrubs logs / emits `release-manifest.json` (`scripts/redact_logs.py --write-manifest`).
   - Generates SLSA build provenance (`actions/attest-build-provenance`, SHA-pinned) and publishes the GitHub Release unless `dry_run == 'true'`.

---

## 3. Logs, Secret Scrubbing & Observability

* **Rule**: Never upload raw CI logs or print signing secrets (`RELEASE_STORE_*`, `GITHUB_TOKEN`, `GH_TOKEN`, `CODACY_PROJECT_TOKEN`, `AIzaSy*`).
* **Log Pipeline**:
  1. Pipe Gradle/test output into `build-logs/*.log` using `tee`.
  2. Always run `python3 scripts/redact_logs.py --log-dir build-logs` under `if: always()` before `actions/upload-artifact`.
  3. On job failure, append only the last 60 scrubbed lines to `$GITHUB_STEP_SUMMARY`.
  4. In the `release` job, pass `--write-manifest` to generate `build-logs/release-manifest.json` containing SHA-256 digests, git metadata, log inventory, and the embedded DORA snapshot.
* **Git Ignore**: `build-logs/` and `release-dist/` must remain listed in `.gitignore`.

---

## 4. DORA Delivery Metrics

* **Dual Implementation**:
  - `scripts/dora_metrics.py` collects Git tags/commits + GitHub Releases & Actions runs (`release.yml`), emits `build-logs/dora-metrics.json`, and appends a Markdown table to `$GITHUB_STEP_SUMMARY`.
  - `DoraMetricsCalculator.kt` provides typed domain calculations and tier evaluation tested on JVM.
* **Tracked Metrics**: Deployment Frequency (30d), Lead Time for Changes (median & mean hours), Change Failure Rate (%), and Time to Restore Service (MTTR hours).

---

## 5. Verification Commands Before Any Release Change

```bash
./harness.sh version v1.2.0
./harness.sh dora v1.2.0
python3 -m unittest discover -s scripts -p "test_*.py" -v
python3 .agents/skills/validate_skills.py
./harness.sh format
./harness.sh release-verify
```

All GitHub Actions `uses:` references in `.github/workflows/*.yml` MUST remain pinned to 40-character commit SHAs.
