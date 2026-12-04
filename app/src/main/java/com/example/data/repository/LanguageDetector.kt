package com.example.data.repository

enum class DetectionSource {
  EXTENSION,
  CONTENT_HEURISTICS,
  DEFAULT,
}

data class LanguageDetectionResult(
  val language: String,
  val source: DetectionSource,
  val suggestedExtension: String? = null,
)

object LanguageDetector {

  fun detectLanguage(filename: String, content: String? = null): String {
    return detectLanguageResult(filename, content).language
  }

  fun detectLanguageResult(filename: String, content: String? = null): LanguageDetectionResult {
    val cleanName = filename.trim()
    val lower = cleanName.lowercase()

    // 1. Check known extension first (excluding .txt / generic filenames)
    val extLanguage = getLanguageByExtension(lower)
    if (extLanguage != null && extLanguage != "Text") {
      return LanguageDetectionResult(
        language = extLanguage,
        source = DetectionSource.EXTENSION,
        suggestedExtension = null,
      )
    }

    // 2. If no specific extension was found or it was .txt, inspect content heuristics
    if (!content.isNullOrBlank()) {
      val contentLang = detectLanguageFromContent(content)
      if (contentLang != null) {
        val suggestedExt = getDefaultExtension(contentLang)
        return LanguageDetectionResult(
          language = contentLang,
          source = DetectionSource.CONTENT_HEURISTICS,
          suggestedExtension = suggestedExt,
        )
      }
    }

    // 3. Fallback
    val finalLang = extLanguage ?: "Text"
    return LanguageDetectionResult(
      language = finalLang,
      source = if (extLanguage != null) DetectionSource.EXTENSION else DetectionSource.DEFAULT,
      suggestedExtension = null,
    )
  }

  fun getLanguageByExtension(filenameOrLower: String): String? {
    val lower = filenameOrLower.lowercase().substringAfterLast('/')
    return when {
      lower.endsWith(".kt") || lower.endsWith(".kts") -> "Kotlin"
      lower.endsWith(".java") -> "Java"
      lower.endsWith(".py") -> "Python"
      lower.endsWith(".js") || lower.endsWith(".jsx") || lower.endsWith(".mjs") -> "JavaScript"
      lower.endsWith(".ts") || lower.endsWith(".tsx") -> "TypeScript"
      lower.endsWith(".json") -> "JSON"
      lower.endsWith(".xml") -> "XML"
      lower.endsWith(".html") || lower.endsWith(".htm") -> "HTML"
      lower.endsWith(".css") || lower.endsWith(".scss") -> "CSS"
      lower.endsWith(".md") || lower.endsWith(".markdown") -> "Markdown"
      lower.endsWith(".yml") || lower.endsWith(".yaml") -> "YAML"
      lower.endsWith(".toml") -> "TOML"
      lower.endsWith(".rs") -> "Rust"
      lower.endsWith(".go") -> "Go"
      lower.endsWith(".swift") -> "Swift"
      lower.endsWith(".rb") -> "Ruby"
      lower.endsWith(".sql") -> "SQL"
      lower.endsWith(".sh") || lower.endsWith(".bash") || lower.endsWith(".zsh") -> "Shell"
      lower.endsWith(".cpp") ||
        lower.endsWith(".cc") ||
        lower.endsWith(".cxx") ||
        lower.endsWith(".hpp") -> "C++"
      lower.endsWith(".c") || lower.endsWith(".h") -> "C"
      lower.endsWith(".php") -> "PHP"
      lower == "makefile" -> "Makefile"
      lower == "dockerfile" -> "Dockerfile"
      lower.endsWith(".txt") -> "Text"
      else -> null
    }
  }

  fun detectLanguageFromContent(content: String): String? {
    val trimmed = content.trim()
    if (trimmed.isEmpty()) return null

    // A. Shebang Heuristic
    val firstLine = trimmed.lineSequence().firstOrNull()?.trim() ?: ""
    if (firstLine.startsWith("#!")) {
      val shebangLower = firstLine.lowercase()
      when {
        shebangLower.contains("python") -> return "Python"
        shebangLower.contains("bash") ||
          shebangLower.contains("/sh") ||
          shebangLower.contains("zsh") -> return "Shell"
        shebangLower.contains("node") -> return "JavaScript"
        shebangLower.contains("ruby") -> return "Ruby"
        shebangLower.contains("perl") -> return "Perl"
        shebangLower.contains("php") -> return "PHP"
      }
    }

    // B. Markup / Structural Heuristics
    if (
      firstLine.startsWith("<?xml", ignoreCase = true) ||
        trimmed.startsWith("<svg", ignoreCase = true)
    ) {
      return "XML"
    }
    if (
      trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
        trimmed.startsWith("<html", ignoreCase = true) ||
        (trimmed.contains("<head>", ignoreCase = true) &&
          trimmed.contains("<body>", ignoreCase = true)) ||
        (trimmed.contains("<div") && trimmed.contains("</div>"))
    ) {
      return "HTML"
    }

    // JSON heuristic: starts with { or [ and contains "key": value
    if (
      (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
        (trimmed.startsWith("[") && trimmed.endsWith("]"))
    ) {
      if (Regex("\"[^\"]+\"\\s*:").containsMatchIn(trimmed)) {
        return "JSON"
      }
    }

    // TOML table header: e.g. [package] or [dependencies]
    if (Regex("^\\[[a-zA-Z0-9_.-]+\\]\\s*$", RegexOption.MULTILINE).containsMatchIn(trimmed)) {
      if (Regex("^[a-zA-Z0-9_.-]+\\s*=\\s*.+$", RegexOption.MULTILINE).containsMatchIn(trimmed)) {
        return "TOML"
      }
    }

    // YAML: document start '---' or key-value pairs without braces
    if (
      trimmed.startsWith("---") &&
        Regex("^[a-zA-Z0-9_-]+:\\s+", RegexOption.MULTILINE).containsMatchIn(trimmed)
    ) {
      return "YAML"
    }

    // SQL heuristic: e.g. SELECT ... FROM, CREATE TABLE, INSERT INTO
    if (
      Regex(
          "\\b(SELECT\\s+[\\s\\S]+?\\s+FROM|CREATE\\s+TABLE|INSERT\\s+INTO|UPDATE\\s+\\w+\\s+SET|DELETE\\s+FROM)\\b",
          RegexOption.IGNORE_CASE,
        )
        .containsMatchIn(trimmed)
    ) {
      return "SQL"
    }

    // Markdown heuristic: markdown headers or bold or link syntax
    if (
      Regex("^#{1,6}\\s+\\S+", RegexOption.MULTILINE).containsMatchIn(trimmed) ||
        (trimmed.contains("```") && trimmed.contains("\n")) ||
        Regex("\\[[^\\]]+\\]\\(https?://[^\\)]+\\)").containsMatchIn(trimmed)
    ) {
      return "Markdown"
    }

    // C. Programming Language Keyword & Signature Heuristics
    // Kotlin vs Java
    val hasKotlinSignatures =
      Regex("\\b(fun\\s+\\w+|val\\s+\\w+|var\\s+\\w+|data\\s+class\\s+\\w+|companion\\s+object)\\b")
        .containsMatchIn(trimmed)
    val hasJavaSignatures =
      Regex(
          "\\b(?:public\\s+static\\s+void\\s+main|System\\.out\\.println|public\\s+class\\s+\\w+|@Override\\s+public)",
        )
        .containsMatchIn(trimmed)

    if (hasKotlinSignatures) return "Kotlin"
    if (hasJavaSignatures) return "Java"

    // Rust
    if (
      Regex("\\b(?:fn\\s+main|let\\s+mut\\s+|pub\\s+fn\\s+|use\\s+std::|println!\\s*\\()")
        .containsMatchIn(trimmed)
    ) {
      return "Rust"
    }

    // Go
    if (
      Regex(
          "\\b(?:package\\s+main|func\\s+main\\s*\\(|func\\s+\\w+\\s*\\(|import\\s*\\(\\s*\"fmt\"|fmt\\.Println)",
        )
        .containsMatchIn(trimmed)
    ) {
      return "Go"
    }

    // Python
    if (
      Regex(
          "\\b(?:def\\s+\\w+\\s*\\(|elif\\s+|import\\s+numpy|from\\s+\\w+\\s+import|__name__\\s*==\\s*['\"]__main__['\"]|print\\s*\\()",
        )
        .containsMatchIn(trimmed)
    ) {
      return "Python"
    }

    // Swift
    if (
      Regex(
          "\\b(?:import\\s+(?:UIKit|SwiftUI|Foundation)|var\\s+body:\\s+some\\s+View|guard\\s+let\\b)",
        )
        .containsMatchIn(trimmed)
    ) {
      return "Swift"
    }

    // C / C++
    if (
      Regex("#include\\s*<[a-zA-Z0-9_.]+>|std::cout|std::endl|\\bint\\s+main\\s*\\(")
        .containsMatchIn(trimmed)
    ) {
      return "C++"
    }

    // TypeScript vs JavaScript
    val hasTsSignatures =
      Regex(
          "\\b(?:interface\\s+\\w+|type\\s+\\w+\\s*=|:\\s*(?:string|number|boolean|any)[\\[\\]\\s,;)=]|as\\s+const\\b)",
        )
        .containsMatchIn(trimmed)
    if (hasTsSignatures) return "TypeScript"

    val hasJsSignatures =
      Regex(
          "\\b(?:console\\.log|const\\s+\\w+\\s*=|let\\s+\\w+\\s*=|function\\s+\\w+\\s*\\(|module\\.exports|export\\s+default)",
        )
        .containsMatchIn(trimmed)
    if (hasJsSignatures) return "JavaScript"

    // CSS
    if (
      Regex("[.#][\\w-]+\\s*\\{[^}]*\\b(?:color|margin|padding|background|display|font-size)\\s*:")
        .containsMatchIn(trimmed)
    ) {
      return "CSS"
    }

    return null
  }

  fun getDefaultExtension(language: String): String? {
    return when (language) {
      "Kotlin" -> ".kt"
      "Java" -> ".java"
      "Python" -> ".py"
      "JavaScript" -> ".js"
      "TypeScript" -> ".ts"
      "JSON" -> ".json"
      "XML" -> ".xml"
      "HTML" -> ".html"
      "CSS" -> ".css"
      "Markdown" -> ".md"
      "YAML" -> ".yml"
      "TOML" -> ".toml"
      "Rust" -> ".rs"
      "Go" -> ".go"
      "Swift" -> ".swift"
      "Ruby" -> ".rb"
      "SQL" -> ".sql"
      "Shell" -> ".sh"
      "C++" -> ".cpp"
      "C" -> ".c"
      "PHP" -> ".php"
      else -> null
    }
  }

  fun applySuggestedExtension(filename: String, extension: String): String {
    val cleanExt = if (extension.startsWith(".")) extension else ".$extension"
    val trimmed = filename.trim()
    if (trimmed.isEmpty()) return "file$cleanExt"
    if (trimmed.endsWith(cleanExt, ignoreCase = true)) return trimmed
    if (trimmed.endsWith(".txt", ignoreCase = true)) {
      return trimmed.substring(0, trimmed.length - 4) + cleanExt
    }
    return "$trimmed$cleanExt"
  }
}
