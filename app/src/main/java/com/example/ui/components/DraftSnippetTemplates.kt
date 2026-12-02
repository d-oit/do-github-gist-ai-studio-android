package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

data class DraftSnippetTemplate(
  val id: String,
  val label: String,
  val filename: String,
  val defaultDescription: String,
  val content: String,
  val defaultTags: List<String>,
)

object DraftSnippetTemplates {
  val all: List<DraftSnippetTemplate> =
    listOf(
      DraftSnippetTemplate(
        id = "kotlin",
        label = "Kotlin",
        filename = "Main.kt",
        defaultDescription = "Kotlin utility snippet",
        content = "fun main() {\n  println(\"Hello from d.o.Gist Hub!\")\n}\n",
        defaultTags = listOf("kotlin"),
      ),
      DraftSnippetTemplate(
        id = "python",
        label = "Python",
        filename = "script.py",
        defaultDescription = "Python helper script",
        content =
          "def main() -> None:\n    print(\"Hello from d.o.Gist Hub!\")\n\n\nif __name__ == \"__main__\":\n    main()\n",
        defaultTags = listOf("python"),
      ),
      DraftSnippetTemplate(
        id = "shell",
        label = "Shell",
        filename = "run.sh",
        defaultDescription = "Bash automation script",
        content = "#!/usr/bin/env bash\nset -euo pipefail\n\necho \"Running task...\"\n",
        defaultTags = listOf("shell", "bash"),
      ),
      DraftSnippetTemplate(
        id = "markdown",
        label = "Markdown",
        filename = "README.md",
        defaultDescription = "Markdown notes",
        content =
          "# Title\n\n- [ ] First task\n- [ ] Second task\n\n```kotlin\n// Code snippet\n```\n",
        defaultTags = listOf("markdown", "notes"),
      ),
      DraftSnippetTemplate(
        id = "json",
        label = "JSON",
        filename = "config.json",
        defaultDescription = "JSON configuration snippet",
        content =
          "{\n  \"name\": \"snippet\",\n  \"version\": \"1.0.0\",\n  \"enabled\": true\n}\n",
        defaultTags = listOf("json", "config"),
      ),
    )
}

@Composable
fun DraftSnippetTemplateRow(
  onSelectTemplate: (DraftSnippetTemplate) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Text(
      text = stringResource(R.string.draft_templates_label),
      fontSize = 12.sp,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.primary,
      modifier = Modifier.padding(bottom = 6.dp),
    )
    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth().testTag("draft_templates_row"),
    ) {
      items(DraftSnippetTemplates.all, key = { it.id }) { template ->
        AssistChip(
          onClick = { onSelectTemplate(template) },
          label = { Text(template.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.testTag("template_chip_${template.id}"),
        )
      }
    }
  }
}
