package com.example.core.util

/**
 * Parses semantic release tags (e.g. `v1.2.3` or `v1.2.3-rc.1`) into Android `versionName`,
 * monotonic `versionCode`, and pre-release metadata matching the GitHub release workflow.
 */
object ReleaseVersionParser {
  private const val MAJOR_MULTIPLIER = 10_000
  private const val MINOR_MULTIPLIER = 100
  private const val MAX_MINOR_OR_PATCH = 99
  private const val FALLBACK_VERSION_CODE = 1

  private val SEMVER_TAG_REGEX = Regex("^v([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:-([0-9A-Za-z.-]+))?$")

  data class ReleaseMetadata(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val isPrerelease: Boolean,
  )

  fun parse(tag: String, fallbackRunNumber: Int = FALLBACK_VERSION_CODE): ReleaseMetadata? {
    val trimmed = tag.trim()
    val match = SEMVER_TAG_REGEX.matchEntire(trimmed) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    if (minor > MAX_MINOR_OR_PATCH || patch > MAX_MINOR_OR_PATCH) return null

    val prereleaseSuffix = match.groupValues[4]
    val computedCode = major * MAJOR_MULTIPLIER + minor * MINOR_MULTIPLIER + patch
    val versionCode =
      if (computedCode > 0) computedCode else fallbackRunNumber.coerceAtLeast(FALLBACK_VERSION_CODE)

    return ReleaseMetadata(
      tag = trimmed,
      versionName = trimmed.removePrefix("v"),
      versionCode = versionCode,
      isPrerelease = prereleaseSuffix.isNotEmpty(),
    )
  }
}
