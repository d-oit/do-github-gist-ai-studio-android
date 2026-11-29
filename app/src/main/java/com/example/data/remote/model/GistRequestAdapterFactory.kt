package com.example.data.remote.model

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import java.lang.reflect.Type

/**
 * Custom Moshi [JsonAdapter.Factory] for [GistRequest] that explicitly serializes `null` entries in
 * [GistRequest.files].
 *
 * GitHub's `PATCH /gists/{id}` endpoint requires `"old_filename.kt": null` in the `files` JSON
 * object to remove or rename an existing file. Moshi omits null map values by default unless
 * `serializeNulls` is enabled while writing the `files` object.
 */
class GistRequestAdapterFactory : JsonAdapter.Factory {
  override fun create(type: Type, annotations: Set<Annotation>, moshi: Moshi): JsonAdapter<*>? {
    if (type != GistRequest::class.java || annotations.isNotEmpty()) return null
    val fileAdapter = moshi.adapter(GistFileRequest::class.java)
    return GistRequestExplicitNullAdapter(fileAdapter)
  }

  private class GistRequestExplicitNullAdapter(
    private val fileAdapter: JsonAdapter<GistFileRequest>
  ) : JsonAdapter<GistRequest>() {

    override fun fromJson(reader: JsonReader): GistRequest {
      var description: String? = null
      var isPublic = false
      val files = linkedMapOf<String, GistFileRequest?>()

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "description" -> {
            if (reader.peek() == JsonReader.Token.NULL) {
              reader.nextNull<Unit>()
              description = null
            } else {
              description = reader.nextString()
            }
          }
          "public" -> isPublic = reader.nextBoolean()
          "files" -> {
            reader.beginObject()
            while (reader.hasNext()) {
              val key = reader.nextName()
              if (reader.peek() == JsonReader.Token.NULL) {
                reader.nextNull<Unit>()
                files[key] = null
              } else {
                files[key] = fileAdapter.fromJson(reader)
              }
            }
            reader.endObject()
          }
          else -> reader.skipValue()
        }
      }
      reader.endObject()
      return GistRequest(description = description, isPublic = isPublic, files = files)
    }

    override fun toJson(writer: JsonWriter, value: GistRequest?) {
      if (value == null) {
        writer.nullValue()
        return
      }
      writer.beginObject()
      if (value.description != null) {
        writer.name("description")
        writer.value(value.description)
      }
      writer.name("public")
      writer.value(value.isPublic)
      writer.name("files")
      val previousSerializeNulls = writer.serializeNulls
      writer.serializeNulls = true
      try {
        writer.beginObject()
        value.files.forEach { (filename, fileReq) ->
          writer.name(filename)
          if (fileReq == null) {
            writer.nullValue()
          } else {
            fileAdapter.toJson(writer, fileReq)
          }
        }
        writer.endObject()
      } finally {
        writer.serializeNulls = previousSerializeNulls
      }
      writer.endObject()
    }
  }
}
