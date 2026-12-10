package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.repository.parseGistId

@Composable
fun DirectImportDialog(
  isImporting: Boolean,
  onDismiss: () -> Unit,
  onImport: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var inputText by remember { mutableStateOf("") }
  var localErrorMessage by remember { mutableStateOf<String?>(null) }
  val clipboardManager = LocalClipboardManager.current

  val isValidFormat =
    remember(inputText) { if (inputText.isBlank()) true else parseGistId(inputText) != null }

  Dialog(
    onDismissRequest = { if (!isImporting) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).testTag("direct_import_dialog"),
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 6.dp,
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Header Icon & Title
        Box(
          modifier =
            Modifier.size(48.dp)
              .background(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(14.dp),
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.CloudDownload,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(28.dp),
          )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = stringResource(R.string.import_gist_dialog_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
          text = stringResource(R.string.import_gist_dialog_desc),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          lineHeight = 18.sp,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Input Field with Paste action
        OutlinedTextField(
          value = inputText,
          onValueChange = {
            inputText = it
            localErrorMessage = null
          },
          label = { Text(stringResource(R.string.import_gist_input_label)) },
          placeholder = {
            Text(
              stringResource(R.string.import_gist_input_placeholder),
              fontSize = 12.sp,
              color = MaterialTheme.colorScheme.outline,
            )
          },
          singleLine = true,
          isError = !isValidFormat || localErrorMessage != null,
          trailingIcon = {
            TextButton(
              onClick = {
                val clipText = clipboardManager.getText()?.text
                if (!clipText.isNullOrBlank()) {
                  inputText = clipText.trim()
                  localErrorMessage = null
                }
              },
              modifier = Modifier.testTag("btn_paste_clipboard"),
            ) {
              Icon(
                imageVector = Icons.Default.ContentPaste,
                contentDescription = stringResource(R.string.import_gist_paste_btn),
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(stringResource(R.string.import_gist_paste_btn), fontSize = 12.sp)
            }
          },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions =
            KeyboardActions(
              onDone = {
                if (inputText.isNotBlank() && isValidFormat && !isImporting) {
                  onImport(inputText.trim())
                }
              },
            ),
          modifier = Modifier.fillMaxWidth().testTag("import_gist_input"),
          shape = RoundedCornerShape(12.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MaterialTheme.colorScheme.primary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )

        // Validation / Error Feedback
        if (!isValidFormat) {
          Spacer(modifier = Modifier.height(6.dp))
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.ErrorOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.import_gist_invalid_id),
              color = MaterialTheme.colorScheme.error,
              fontSize = 12.sp,
              modifier = Modifier.testTag("import_gist_error_text"),
            )
          }
        } else if (localErrorMessage != null) {
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = localErrorMessage ?: "",
            color = MaterialTheme.colorScheme.error,
            fontSize = 12.sp,
            modifier = Modifier.testTag("import_gist_error_text"),
          )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Action Buttons (Cancel / Submit)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onDismiss,
            enabled = !isImporting,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_cancel_import"),
          ) {
            Text(stringResource(R.string.import_gist_cancel_btn))
          }

          Button(
            onClick = {
              val clean = inputText.trim()
              if (parseGistId(clean) == null) {
                localErrorMessage = "Invalid GitHub Gist URL or ID"
              } else {
                onImport(clean)
              }
            },
            enabled = inputText.isNotBlank() && isValidFormat && !isImporting,
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            modifier = Modifier.weight(1.3f).height(48.dp).testTag("btn_submit_import"),
          ) {
            if (isImporting) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp).testTag("import_gist_loading"),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
              )
            } else {
              Text(
                stringResource(R.string.import_gist_submit_btn),
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
      }
    }
  }
}
