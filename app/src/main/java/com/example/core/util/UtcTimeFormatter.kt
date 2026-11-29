package com.example.core.util

import android.os.Build
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Centralized UTC ISO-8601 timestamp helper safe across API 24+. */
object UtcTimeFormatter {
  private const val ISO_8601_UTC_PATTERN = "yyyy-MM-dd'T'HH:mm:ss'Z'"

  fun nowIsoUtc(): String {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      DateTimeFormatter.ISO_INSTANT.format(Instant.now())
    } else {
      SimpleDateFormat(ISO_8601_UTC_PATTERN, Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date())
    }
  }
}
