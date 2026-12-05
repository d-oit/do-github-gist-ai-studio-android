# Android Production Release Workflow Runbook

This runbook documents the end-to-end release engineering, versioning, testing, security verification, log scrubbing, and DORA observability pipeline for **d.o.Gist Hub**.

---

## 1. Architecture Overview

Releases are driven by `.github/workflows/release.yml` across three sequential, dependency-gated jobs:

1. **`preflight-and-static`** — Semantic version tag validation, monotonic `versionCode` calculation, wrapper integrity (`./harness.sh wrapper-check`), Spotless formatting, Detekt static analysis, and Android Lint (`:app:lintDebug` + `:app:lintVitalRelease`).
2. **`e2e-and-verify`** — Python release script unit tests (`scripts/test_release_scripts.py`), Tier-1 Robolectric E2E tests (`*E2ETest`), Tier-2/3 unit & integration tests (`:app:testDebugUnitTest`), Roborazzi visual screenshot baselines (`:app:verifyRoborazziDebug`), and JaCoCo coverage (`:app:jacocoTestReportDebug`).
3. **`release`** (`environment: production`) — Ephemeral upload-keystore decoding, R8-minified APK & Play-ready AAB compilation, `apksigner` / `jarsigner` verification, versioned asset staging with `.sha256` digests, DORA metrics calculation, secret-scrubbed log archival + `release-manifest.json`, SLSA build provenance attestation (`actions/attest-build-provenance`), and GitHub Release publishing.

---

## 2. Semantic Versioning & `CHANGELOG.md`

### Tag Format & Monotonic `versionCode`
* Tags must follow `vMAJOR.MINOR.PATCH[-prerelease]` (validated by `ReleaseVersionParser.kt`, `./harness.sh version`, and `release.yml`).
* `versionName` strips the leading `v` (e.g., `v1.2.3` → `1.2.3`, `v1.2.3-rc.1` → `1.2.3-rc.1`).
* `versionCode` is derived monotonically:
  ```text
  versionCode = major * 10_000 + minor * 100 + patch
  ```
  `minor` and `patch` are bounded to `0..99`. For `v0.0.0-*` smoke tags, `versionCode` falls back to `github.run_number` (or `1` locally) so Android builds never emit `versionCode = 0`.
* `app/build.gradle.kts` reads `RELEASE_VERSION_NAME` and `RELEASE_VERSION_CODE` from Gradle properties (`-P`) or environment variables, defaulting cleanly to `"1.0"` and `1` for local dev builds.
* **In-App Display**: Settings (`ConfigScreen.kt`) renders `ConfigVersionInfoCard` displaying `BuildConfig.VERSION_NAME`, `BuildConfig.VERSION_CODE`, and `BuildConfig.BUILD_TYPE`.

### Release Preparation Checklist
1. Move items from `## [Unreleased]` in `CHANGELOG.md` into a new `## [X.Y.Z] - YYYY-MM-DD` section.
2. Verify tag math locally:
   ```bash
   ./harness.sh version vX.Y.Z
   ```
3. Run pre-release verification locally:
   ```bash
   ./harness.sh format
   ./harness.sh release-verify
   ```
4. Test a dry-run dispatch in GitHub Actions (`workflow_dispatch` with `dry_run: true`) before pushing an annotated tag (`git tag -a vX.Y.Z -m "Release vX.Y.Z"`).

---

## 3. Production Signing, Security & Play Distribution

### GitHub `production` Environment
Configure a **`production`** GitHub Environment with **Required Reviewers** enabled and define the following Environment Secrets:

| Secret | Purpose |
| :--- | :--- |
| `RELEASE_STORE_FILE_BASE64` | Base64-encoded upload keystore (`.jks` / `.keystore`) |
| `RELEASE_STORE_PASSWORD` | Keystore store password |
| `RELEASE_KEY_ALIAS` | Upload signing key alias |
| `RELEASE_KEY_PASSWORD` | Key password for `RELEASE_KEY_ALIAS` |
| `CODACY_PROJECT_TOKEN` | *(Optional)* Repo secret for JaCoCo coverage upload |

### Hardening Controls
* **Concurrency Protection**: `cancel-in-progress: false` ensures an in-flight release cannot be cancelled mid-publish.
* **SHA-Pinned Actions**: Every third-party action in `.github/workflows/*.yml` is pinned to an immutable 40-character commit SHA.
* **Ephemeral Keystore Cleanup**: The keystore is decoded only inside `${{ runner.temp }}/release.keystore` (`chmod 600`) and unconditionally removed in a subsequent `if: always()` step.
* **Binary Signature Verification**:
  - APK checked with Android SDK `apksigner verify --verbose --print-certs`.
  - AAB checked with JDK `jarsigner -verify -verbose`.
* **R8 Minification & Deobfuscation**: `isMinifyEnabled = true` and `isShrinkResources = true` run on release builds while keeping `SourceFile` and `LineNumberTable` attributes in `app/proguard-rules.pro`. Versioned `d-o-gist-hub-${VTAG}-mapping.txt` is archived alongside binaries.
* **SLSA Provenance**: `actions/attest-build-provenance` signs cryptographically verifiable build provenance attestations for both the APK and AAB.

### Google Play Console Extension (Optional)
The workflow builds a Play-ready AAB (`d-o-gist-hub-${VTAG}.aab`) and R8 mapping file. To publish to Google Play Console's `internal` track under Play App Signing, add a service-account `PLAY_CONFIG_JSON` secret in `production` and chain a `r0adkll/upload-google-play` step (SHA-pinned) after signature verification.

---

## 4. Logs, Secret Scrubbing & Failure Diagnostics

* All Gradle and test stages tee output into `build-logs/`:
  - `build-logs/static-gate.log`
  - `build-logs/e2e-verify.log`
  - `build-logs/release-build.log`
  - `build-logs/signature-verify.log`
* **`scripts/redact_logs.py`** runs unconditionally (`if: always()`) before artifact upload to scrub GitHub PATs (`github_pat_*`, `ghp_*`), Bearer headers, Gemini keys (`AIzaSy*`), keystore passwords, and token variables.
* On failures in static or E2E gates, the last 60 scrubbed lines are appended directly to `$GITHUB_STEP_SUMMARY` for instant triage without downloading artifacts.
* `scripts/redact_logs.py --write-manifest` generates `build-logs/release-manifest.json` capturing version metadata, SHA-256 digests of staged binaries, scrubbed log filenames, and the DORA snapshot.

---

## 5. DORA Delivery Metrics

DORA metrics are evaluated over a rolling 30-day window (`DoraMetricsCalculator.kt` and `scripts/dora_metrics.py`):

* **Deployment Frequency**: Published GitHub Releases (or `v*` git tags locally) over 30 days (`ELITE >= 1/day`, `HIGH >= 1/week`, `MEDIUM >= 1/month`).
* **Lead Time for Changes**: Median and mean hours from commits since the previous `v*` tag to release completion (`ELITE <= 24h`, `HIGH <= 168h`, `MEDIUM <= 720h`).
* **Change Failure Rate**: Percentage of completed `release.yml` runs ending in `failure`, excluding `cancelled` runs (`ELITE <= 5%`, `HIGH <= 10%`, `MEDIUM <= 15%`).
* **Time to Restore Service (MTTR)**: Mean hours from the first `failure` run to the subsequent `success` recovery run (`ELITE <= 1h`, `HIGH <= 24h`, `MEDIUM <= 168h`).

Run locally anytime via:
```bash
./harness.sh dora v0.1.0
```
The JSON output is written to `build-logs/dora-metrics.json` (git-ignored) and printed as a Markdown summary table.
