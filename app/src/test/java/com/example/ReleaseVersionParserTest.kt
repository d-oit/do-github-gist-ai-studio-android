package com.example

import com.example.core.util.ReleaseVersionParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionParserTest {

  @Test
  fun parseValidSemanticTagComputesVersionCodeAndName() {
    val parsed = ReleaseVersionParser.parse("v1.2.3")
    assertNotNull(parsed)
    assertEquals("v1.2.3", parsed?.tag)
    assertEquals("1.2.3", parsed?.versionName)
    assertEquals(10203, parsed?.versionCode)
    assertFalse(parsed?.isPrerelease ?: true)
  }

  @Test
  fun parsePrereleaseTagSetsPrereleaseFlag() {
    val parsed = ReleaseVersionParser.parse("v2.4.0-rc.1")
    assertNotNull(parsed)
    assertEquals("2.4.0-rc.1", parsed?.versionName)
    assertEquals(20400, parsed?.versionCode)
    assertTrue(parsed?.isPrerelease ?: false)
  }

  @Test
  fun parseZeroVersionFallsBackToRunNumber() {
    val parsed = ReleaseVersionParser.parse("v0.0.0-rc.7", fallbackRunNumber = 42)
    assertNotNull(parsed)
    assertEquals(42, parsed?.versionCode)
    assertTrue(parsed?.isPrerelease ?: false)
  }

  @Test
  fun parseRejectsInvalidOrOutOfBoundsTags() {
    assertNull(ReleaseVersionParser.parse("1.2.3"))
    assertNull(ReleaseVersionParser.parse("v1.2"))
    assertNull(ReleaseVersionParser.parse("release-1"))
    assertNull(ReleaseVersionParser.parse("v1.100.0"))
  }

  @Test
  fun releaseWorkflowContainsRequiredSecurityAndVerificationGates() {
    val workflowFile = locateWorkspaceFile(".github/workflows/release.yml")
    assertTrue("release.yml should exist", workflowFile.exists())
    val yaml = workflowFile.readText()

    assertTrue(yaml.contains("workflow_dispatch:"))
    assertTrue(yaml.contains("cancel-in-progress: false"))
    assertTrue(yaml.contains("preflight-and-static:"))
    assertTrue(yaml.contains("e2e-and-verify:"))
    assertTrue(yaml.contains("name: production"))
    assertTrue(yaml.contains("lintVitalRelease"))
    assertTrue(yaml.contains("verifyRoborazziDebug"))
    assertTrue(yaml.contains("bundleRelease"))
    assertTrue(yaml.contains("assembleRelease"))
    assertTrue(yaml.contains("apksigner") && yaml.contains("verify --verbose --print-certs"))
    assertTrue(yaml.contains("jarsigner -verify"))
    assertTrue(yaml.contains("rm -f \"\${{ runner.temp }}/release.keystore\""))
    assertTrue(yaml.contains("actions/attest-build-provenance@"))
    assertTrue(yaml.contains("GITHUB_STEP_SUMMARY"))
    assertTrue(yaml.contains("scripts/dora_metrics.py"))
    assertTrue(yaml.contains("scripts/redact_logs.py"))
    assertTrue(yaml.contains("--write-manifest"))
    assertTrue(yaml.contains("d-o-gist-hub-\${VTAG}.apk"))
    assertTrue(yaml.contains("d-o-gist-hub-\${VTAG}.aab"))
    assertTrue(yaml.contains("d-o-gist-hub-\${VTAG}-mapping.txt"))
    assertTrue(yaml.contains("tail -n 60 build-logs/static-gate.log"))
    assertTrue(yaml.contains("tail -n 60 build-logs/e2e-verify.log"))
    assertFalse(
      "Uses statements must be pinned to 40-char commit SHAs, not floating tags",
      Regex("uses:\\s+[^@]+@v\\d+").containsMatchIn(yaml),
    )
  }

  @Test
  fun releaseDocsChangelogScriptsAndSkillExist() {
    assertTrue(locateWorkspaceFile("CHANGELOG.md").exists())
    assertTrue(locateWorkspaceFile("docs/RELEASE_WORKFLOW.md").exists())
    assertTrue(locateWorkspaceFile("scripts/dora_metrics.py").exists())
    assertTrue(locateWorkspaceFile("scripts/redact_logs.py").exists())
    assertTrue(locateWorkspaceFile("scripts/test_release_scripts.py").exists())
    assertTrue(locateWorkspaceFile(".agents/skills/android-release-ops/SKILL.md").exists())
  }

  @Test
  fun allWorkflowsPinExternalActionsToCommitSha() {
    val workflowsDir = locateWorkspaceFile(".github/workflows")
    assertTrue("workflows directory should exist", workflowsDir.isDirectory)
    val workflowFiles =
      workflowsDir
        .listFiles { file ->
          file.isFile && (file.name.endsWith(".yml") || file.name.endsWith(".yaml"))
        }
        ?.toList()
        .orEmpty()
    assertTrue("Expected at least one workflow file", workflowFiles.isNotEmpty())

    val externalUsesPattern = Regex("""uses:\s+([^./\s][^@\s]*)@([^\s#]+)""")
    val sha40Pattern = Regex("^[0-9a-f]{40}$")
    workflowFiles.forEach { file ->
      val content = file.readText()
      externalUsesPattern.findAll(content).forEach { match ->
        val actionName = match.groupValues[1]
        val ref = match.groupValues[2]
        assertTrue(
          "Action '$actionName@$ref' in ${file.name} must be pinned to a 40-char commit SHA",
          sha40Pattern.matches(ref),
        )
      }
    }
  }

  @Test
  fun dependabotConfigGroupsCoupledDependenciesAndActions() {
    val dependabotFile = locateWorkspaceFile(".github/dependabot.yml")
    assertTrue("dependabot.yml should exist", dependabotFile.exists())
    val yaml = dependabotFile.readText()

    assertTrue(yaml.contains("package-ecosystem: \"gradle\""))
    assertTrue(yaml.contains("package-ecosystem: \"github-actions\""))
    assertTrue(yaml.contains("room:"))
    assertTrue(yaml.contains("androidx.room:*"))
    assertTrue(yaml.contains("roborazzi:"))
    assertTrue(yaml.contains("io.github.takahirom.roborazzi:*"))
    assertTrue(yaml.contains("github-actions:"))
  }

  @Test
  fun versionCatalogKeepsCoupledDependenciesAlignedAndUpToDate() {
    val catalogFile = locateWorkspaceFile("gradle/libs.versions.toml")
    assertTrue("libs.versions.toml should exist", catalogFile.exists())
    val toml = catalogFile.readText()

    fun extractVersion(key: String): String {
      val match = Regex("""(?m)^$key\s*=\s*"([^"]+)"\s*$""").find(toml)
      assertNotNull("Expected version key '$key' in libs.versions.toml", match)
      return match!!.groupValues[1]
    }

    val roomRuntime = extractVersion("roomRuntime")
    val roomKtx = extractVersion("roomKtx")
    val roomCompiler = extractVersion("roomCompiler")
    assertEquals("roomRuntime and roomKtx must match", roomRuntime, roomKtx)
    assertEquals("roomRuntime and roomCompiler must match", roomRuntime, roomCompiler)
    assertEquals("2.8.5", roomRuntime)

    assertEquals("1.80.0", extractVersion("roborazzi"))
    assertEquals("8.12.0", extractVersion("spotless"))
    assertEquals("1.1.0", extractVersion("securityCrypto"))
  }

  private fun locateWorkspaceFile(relativePath: String): File {
    val direct = File(relativePath)
    if (direct.exists()) return direct
    val parent = File("..", relativePath)
    if (parent.exists()) return parent
    return direct
  }
}
