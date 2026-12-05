# DORA Metrics & Semantic Versioning Reference

Detailed specifications for `ReleaseVersionParser.kt`, `DoraMetricsCalculator.kt`, `scripts/dora_metrics.py`, and `scripts/redact_logs.py`.

---

## 1. Semantic Version & `versionCode` Formula

| Tag Input | `versionName` | `versionCode` | `isPrerelease` | Notes |
| :--- | :--- | :---: | :---: | :--- |
| `v1.2.3` | `1.2.3` | `10203` | `false` | Production tag (`1*10000 + 2*100 + 3`) |
| `v2.4.0-rc.1` | `2.4.0-rc.1` | `20400` | `true` | Hyphen suffix sets prerelease flag |
| `v0.0.0-rc.7` | `0.0.0-rc.7` | `run_number` | `true` | Fallback prevents `versionCode == 0` |
| `v1.100.0` | *Rejected* | — | — | `minor`/`patch` capped at `99` to prevent collision |

Both `ReleaseVersionParser.parse(...)` (Kotlin) and `harness.sh version` / `release.yml` enforce the exact same regex and upper bounds.

---

## 2. DORA Classification Thresholds (30-Day Rolling Window)

| Metric | ELITE | HIGH | MEDIUM | LOW | NO_DATA |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Deployment Frequency** | `>= 1.0 / day` (`>= 30` in 30d) | `>= 1.0 / week` | `>= 1 / 30d` | `0` releases in 30d | — |
| **Lead Time for Changes** | `<= 24h` median | `<= 168h` (1 wk) | `<= 720h` (30d) | `> 720h` | `0` commits in range |
| **Change Failure Rate** | `<= 5%` | `<= 10%` | `<= 15%` | `> 15%` | `0` completed runs |
| **Mean Time to Restore** | `<= 1h` | `<= 24h` | `<= 168h` (1 wk) | `> 168h` | `0` failure→success recoveries |

### Calculation Rules
* **Cancelled runs**: Excluded from Change Failure Rate and MTTR denominators.
* **MTTR recovery pairing**: Starts timer at the `updated_at` timestamp of the first `FAILURE` run after a healthy state and stops at the `updated_at` timestamp of the next `SUCCESS` run.
* **Zero External Dependencies**: Both `scripts/dora_metrics.py` and `scripts/redact_logs.py` use only Python 3 standard library modules (`urllib`, `json`, `subprocess`, `re`, `hashlib`) so they execute reliably in minimal CI containers and AI Studio sandboxes.

---

## 3. Log Redaction Patterns (`scripts/redact_logs.py`)

Before uploading any file under `build-logs/`, `redact_logs.py` replaces matches in-place:
* Fine-grained GitHub PATs (`github_pat_*`) → `[REDACTED_PAT]`
* Classic/OAuth GitHub tokens (`ghp_`, `gho_`, `ghu_`, `ghs_`, `ghr_`) → `[REDACTED_PAT]`
* Bearer headers (`Authorization: Bearer <token>`) → `Authorization: Bearer [REDACTED]`
* Google/Gemini API keys (`AIzaSy...`) → `[REDACTED_GEMINI_KEY]`
* Keystore / token env assignments (`RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_STORE_FILE_BASE64`, `CODACY_PROJECT_TOKEN`, `GITHUB_TOKEN`, `GH_TOKEN`) → `<KEY>= [REDACTED]`

`--write-manifest` emits `build-logs/release-manifest.json` (`schema_version: 1`) summarizing version metadata, artifact byte sizes + SHA-256 digests, scrubbed log filenames, and the embedded DORA JSON snapshot.
