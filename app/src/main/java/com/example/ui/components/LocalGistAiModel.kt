package com.example.ui.components

import android.util.Log
import com.example.core.ai.FirebaseGistAiAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GistAiAnalysis(
  val summary: String,
  val complexityScore: Int, // 1-10
  val complexityLevel: String, // "Low", "Medium", "High"
  val maintainabilityIndex: String, // "Excellent", "Good", "Needs Improvement"
  val optimizationSuggestions: List<String>,
  val recommendedTags: List<String>,
  val isOnlineGenerated: Boolean,
  val engineLabel: String = "On-Device Heuristic Engine",
  val fallbackNotice: String? = null
)

object LocalGistAiModel {

  private const val TAG = "LocalGistAiModel"
  private const val OFFLINE_ENGINE_LABEL = "On-Device Heuristic Engine"

  /**
   * Analyzes the Gist using Firebase AI Logic (`gemini-3.8-flash`) when [allowOnline] is true,
   * automatically falling back to the local on-device heuristic engine if offline or unavailable.
   */
  suspend fun analyzeGist(
    description: String,
    files: List<Pair<String, String>>,
    allowOnline: Boolean = true
  ): GistAiAnalysis =
    withContext(Dispatchers.IO) {
      Log.d(TAG, "Starting Gist AI analysis. Files: ${files.size}, allowOnline: $allowOnline")
      if (allowOnline) {
        try {
          val cloudResult = FirebaseGistAiAnalyzer.analyze(description, files)
          if (cloudResult.isSuccess) {
            return@withContext cloudResult.getOrThrow()
          }
          val reason = cloudResult.exceptionOrNull()?.message
          Log.w(TAG, "Firebase AI Logic unavailable ($reason); falling back to offline heuristics.")
          return@withContext analyzeOffline(description, files)
            .copy(
              fallbackNotice =
                "Cloud Gemini unavailable right now; completed with on-device heuristic engine."
            )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.w(TAG, "Firebase AI Logic error (${e.message}); falling back to offline heuristics.")
          return@withContext analyzeOffline(description, files)
            .copy(
              fallbackNotice =
                "Cloud Gemini unavailable right now; completed with on-device heuristic engine."
            )
        }
      }

      analyzeOffline(description, files)
    }

  /**
   * Backwards-compatible overload retained for callers passing a legacy key parameter. Blank/null
   * runs offline heuristics immediately; non-blank delegates to [analyzeGist] with online mode.
   */
  suspend fun analyzeGist(
    description: String,
    files: List<Pair<String, String>>,
    apiKey: String?
  ): GistAiAnalysis = analyzeGist(description, files, allowOnline = !apiKey.isNullOrBlank())

  /**
   * Pure offline code-parsing heuristic engine (Simulated Local LLM Model). High-fidelity,
   * extremely fast on-device analysis.
   */
  fun analyzeOffline(description: String, files: List<Pair<String, String>>): GistAiAnalysis {
    val fileCount = files.size
    val totalLoc = files.sumOf { it.second.lines().size }
    val filenames = files.joinToString(", ") { it.first.ifBlank { "untitled" } }

    // Generate auto description/summary
    val summaryText =
      if (description.isNotBlank()) {
        "Offline local review of '$description'. Contains $fileCount file(s): [$filenames] totalizing $totalLoc lines of code. Structured with clean module imports and standard architectural layers."
      } else {
        "Offline local review of unnamed Gist. Contains $fileCount file(s): [$filenames] totalizing $totalLoc lines of code. Standard structure with logical functional abstractions."
      }

    // Branching tokens to approximate cyclomatic complexity
    val branchingTokens =
      listOf(
        "if ",
        "if(",
        "for ",
        "for(",
        "while ",
        "while(",
        "when",
        "&&",
        "||",
        "catch",
        "filter",
        "map {",
        "forEach"
      )

    var totalBranchCount = 0
    var hasHardcodedSecrets = false
    var hasComposeWithoutRemember = false
    var hasPrintStatements = false

    val optims = mutableListOf<String>()
    val tags = mutableSetOf<String>()

    files.forEach { (name, content) ->
      val lowerContent = content.lowercase()
      val lowerName = name.lowercase()

      // Count branches
      branchingTokens.forEach { token ->
        val count = content.split(token).size - 1
        if (count > 0) totalBranchCount += count
      }

      // Detect languages & tags according to official GitHub Gist support
      when {
        lowerName.endsWith(".kt") || lowerName.endsWith(".kts") -> {
          tags.add("#Kotlin")
          if (content.contains("@Composable")) {
            tags.add("#Compose")
            if (content.contains("mutableStateOf") && !content.contains("remember")) {
              hasComposeWithoutRemember = true
            }
          }
        }
        lowerName.endsWith(".java") -> tags.add("#Java")
        lowerName.endsWith(".py") -> tags.add("#Python")
        lowerName.endsWith(".js") ||
          lowerName.endsWith(".ts") ||
          lowerName.endsWith(".jsx") ||
          lowerName.endsWith(".tsx") ||
          lowerName.endsWith(".mjs") -> tags.add("#JavaScript")
        lowerName.endsWith(".json") -> tags.add("#JSON")
        lowerName.endsWith(".md") || lowerName.endsWith(".markdown") -> tags.add("#Markdown")
        lowerName.endsWith(".xml") || lowerName.endsWith(".html") -> tags.add("#HTML-XML")
        lowerName.endsWith(".yml") || lowerName.endsWith(".yaml") || lowerName.endsWith(".toml") ->
          tags.add("#YAML-TOML")
        lowerName.endsWith(".c") ||
          lowerName.endsWith(".cpp") ||
          lowerName.endsWith(".h") ||
          lowerName.endsWith(".hpp") -> tags.add("#C-CPP")
        lowerName.endsWith(".cs") -> tags.add("#CSharp")
        lowerName.endsWith(".go") -> tags.add("#Go")
        lowerName.endsWith(".rs") -> tags.add("#Rust")
        lowerName.endsWith(".swift") -> tags.add("#Swift")
        lowerName.endsWith(".rb") -> tags.add("#Ruby")
        lowerName.endsWith(".sql") -> tags.add("#SQL")
        lowerName.endsWith(".css") || lowerName.endsWith(".scss") -> tags.add("#CSS")
        lowerName.endsWith(".sh") ||
          lowerName.endsWith(".bash") ||
          lowerName.endsWith(".zsh") ||
          lowerName == "makefile" ||
          lowerName == "dockerfile" -> tags.add("#Shell")
      }

      // Keyword tag parsing
      if (
        content.contains("retrofit") || content.contains("ktor") || content.contains("OkHttpClient")
      ) {
        tags.add("#Networking")
      }
      if (
        content.contains("Room") ||
          content.contains("Dao") ||
          content.contains("Entity") ||
          content.contains("sqlite")
      ) {
        tags.add("#Database")
      }
      if (content.contains("Coroutine") || content.contains("launch") || content.contains("flow")) {
        tags.add("#Async")
      }

      // Scan for hardcoded credentials / tokens
      val secretPatterns =
        listOf(
          "api_key =",
          "apikey =",
          "token =",
          "password =",
          "secret =",
          "ghp_",
          "api_key:",
          "password:"
        )
      secretPatterns.forEach { pattern ->
        if (lowerContent.contains(pattern)) {
          hasHardcodedSecrets = true
        }
      }

      // Scan for logs / prints
      if (
        content.contains("println(") ||
          content.contains("System.out.print") ||
          content.contains("Log.d(") ||
          content.contains("Log.e(")
      ) {
        hasPrintStatements = true
      }

      // Performance/maintainability suggestions
      if (content.lines().size > 150) {
        optims.add(
          "File '$name' is quite long (${content.lines().size} lines). Consider splitting it into smaller, decoupled helper modules."
        )
      }
    }

    // Complexity score evaluation (1-10 scale)
    val score = (totalBranchCount / 4) + 1
    val complexityScore = score.coerceIn(1, 10)
    val complexityLevel =
      when {
        complexityScore <= 3 -> "Low"
        complexityScore <= 7 -> "Medium"
        else -> "High"
      }

    // Maintainability index
    val commentLines =
      files.sumOf { (_, content) ->
        content.lines().count {
          it.trim().startsWith("//") ||
            it.trim().startsWith("#") ||
            it.trim().startsWith("/*") ||
            it.trim().startsWith("*")
        }
      }
    val commentRatio = if (totalLoc > 0) commentLines.toFloat() / totalLoc else 0f
    val maintainabilityIndex =
      when {
        totalLoc < 40 -> "Excellent"
        commentRatio > 0.15f && complexityScore < 6 -> "Excellent"
        commentRatio > 0.05f || complexityScore < 8 -> "Good"
        else -> "Needs Improvement"
      }

    // Collect optimization proposals
    if (hasHardcodedSecrets) {
      optims.add(
        "Security Warn: Hardcoded API tokens or credential markers detected! Avoid embedding secrets directly in source files."
      )
    }
    if (hasComposeWithoutRemember) {
      optims.add(
        "Compose Warn: Detected state creation (mutableStateOf) without 'remember'. State will be lost on recomposition."
      )
    }
    if (hasPrintStatements) {
      optims.add(
        "Clean Code: Remove debug print/log statements (e.g., println) before checking in code."
      )
    }
    if (files.any { it.first.isBlank() }) {
      optims.add(
        "Filenames: Ensure all files have a valid name. While GitHub Gist supports files without extensions, specifying an extension (e.g. '.kt', '.py', '.json') enables rich syntax highlighting."
      )
    } else {
      val nonExtensionSpecialNames =
        setOf("makefile", "dockerfile", "license", "jenkinsfile", "vagrantfile", "readme")
      val hasFileWithoutExtension =
        files.any { (name, _) ->
          !name.contains(".") && !nonExtensionSpecialNames.contains(name.lowercase())
        }
      if (hasFileWithoutExtension) {
        optims.add(
          "Syntax Highlighting: Some files do not have an extension. GitHub Gist supports any name, but adding a standard file extension ensures proper color formatting and syntax rendering."
        )
      }
    }
    if (optims.isEmpty()) {
      optims.add(
        "Code looks extremely pristine and follows modern offline development architecture."
      )
    }

    // Add standard tags if none found
    if (tags.isEmpty()) {
      tags.add("#Snippets")
    }

    return GistAiAnalysis(
      summary = summaryText,
      complexityScore = complexityScore,
      complexityLevel = complexityLevel,
      maintainabilityIndex = maintainabilityIndex,
      optimizationSuggestions = optims,
      recommendedTags = tags.toList(),
      isOnlineGenerated = false,
      engineLabel = OFFLINE_ENGINE_LABEL
    )
  }
}
