package com.example.core.ai

import com.example.ui.components.GistAiAnalysis
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cloud code analyzer powered by Firebase AI Logic (`gemini-3.8-flash`) with strict structured JSON
 * output. Initialized lazily so local unit tests and offline flows never trigger SDK instantiation.
 */
object FirebaseGistAiAnalyzer {
  const val MODEL_NAME = "gemini-3.8-flash"
  const val ENGINE_LABEL = "Gemini 3.8 Flash (Firebase AI Logic)"
  private const val REQUEST_TIMEOUT_MS = 60_000L
  private const val MAX_PROMPT_CHARS_PER_FILE = 12_000
  private const val MIN_COMPLEXITY_SCORE = 1
  private const val MAX_COMPLEXITY_SCORE = 10
  private const val DEFAULT_COMPLEXITY_SCORE = 4

  private val generativeModel by lazy {
    val responseSchema =
      Schema.obj(
        mapOf(
          "summary" to Schema.string("Concise 2-sentence engineering summary of the Gist."),
          "complexityScore" to Schema.integer("Code complexity score between 1 and 10."),
          "complexityLevel" to Schema.enumeration(listOf("Low", "Medium", "High")),
          "maintainabilityIndex" to
            Schema.enumeration(listOf("Excellent", "Good", "Needs Improvement")),
          "optimizationSuggestions" to
            Schema.array(Schema.string("Actionable clean-code, security, or performance tip.")),
          "recommendedTags" to
            Schema.array(Schema.string("Short hashtag starting with #, e.g. #Kotlin.")),
        ),
      )

    Firebase.ai(backend = GenerativeBackend.googleAI())
      .generativeModel(
        modelName = MODEL_NAME,
        generationConfig =
          generationConfig {
            temperature = 0.2f
            responseMimeType = "application/json"
            this.responseSchema = responseSchema
          },
      )
  }

  suspend fun analyze(
    description: String,
    files: List<Pair<String, String>>,
  ): Result<GistAiAnalysis> {
    return try {
      val prompt = buildPrompt(description, files)
      val response = withTimeout(REQUEST_TIMEOUT_MS) { generativeModel.generateContent(prompt) }
      val rawText =
        response.text?.trim()?.takeIf { it.isNotEmpty() }
          ?: return Result.failure(IllegalStateException("Gemini returned an empty response"))
      Result.success(parseStructuredJson(rawText))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  internal fun parseStructuredJson(rawJson: String): GistAiAnalysis {
    val cleanJson = rawJson.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val json = JSONObject(cleanJson)

    val summary =
      json.optString("summary").takeIf { it.isNotBlank() } ?: "Analyzed with $ENGINE_LABEL."
    val score =
      json
        .optInt("complexityScore", DEFAULT_COMPLEXITY_SCORE)
        .coerceIn(MIN_COMPLEXITY_SCORE, MAX_COMPLEXITY_SCORE)
    val level =
      json.optString("complexityLevel").takeIf { it in setOf("Low", "Medium", "High") }
        ?: when {
          score <= 3 -> "Low"
          score <= 7 -> "Medium"
          else -> "High"
        }
    val maintainability =
      json.optString("maintainabilityIndex").takeIf {
        it in setOf("Excellent", "Good", "Needs Improvement")
      } ?: "Good"

    val suggestions =
      json.optJSONArray("optimizationSuggestions").toNonBlankStringList().ifEmpty {
        listOf("Code structure looks clean and well-organized.")
      }
    val tags =
      json
        .optJSONArray("recommendedTags")
        .toNonBlankStringList()
        .map { if (it.startsWith("#")) it else "#$it" }
        .distinct()
        .ifEmpty { listOf("#Gist") }

    return GistAiAnalysis(
      summary = summary,
      complexityScore = score,
      complexityLevel = level,
      maintainabilityIndex = maintainability,
      optimizationSuggestions = suggestions,
      recommendedTags = tags,
      isOnlineGenerated = true,
      engineLabel = ENGINE_LABEL,
    )
  }

  private fun JSONArray?.toNonBlankStringList(): List<String> {
    if (this == null) return emptyList()
    val result = mutableListOf<String>()
    for (i in 0 until length()) {
      val value = optString(i).trim()
      if (value.isNotEmpty()) {
        result.add(value)
      }
    }
    return result
  }

  private fun buildPrompt(description: String, files: List<Pair<String, String>>): String {
    return buildString {
      appendLine(
        "You are a senior software engineer reviewing a GitHub Gist. Analyze all files carefully and return the structured JSON object.",
      )
      appendLine("Description: ${description.ifBlank { "(none)" }}")
      files.forEachIndexed { index, (name, content) ->
        appendLine("--- File #${index + 1}: ${name.ifBlank { "untitled" }} ---")
        appendLine(content.take(MAX_PROMPT_CHARS_PER_FILE))
      }
      appendLine(
        "Provide 2-5 concise, actionable optimizationSuggestions (security, correctness, maintainability) and 3-5 recommendedTags starting with #.",
      )
    }
  }
}
