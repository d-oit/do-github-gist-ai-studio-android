package com.example.data.remote.model

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import java.lang.reflect.Type

/**
 * Custom Moshi [JsonAdapter.Factory] for [GistRequest] and [UpdateGistRequest] that explicitly
 * serializes `null` entries in `files`.
 *
 * GitHub's `PATCH /gists/{id}` endpoint requires `"old_filename.kt": null` in the `files` JSON
 * object to remove or rename an existing file. Moshi omits null map values by default unless
 * `serializeNulls` is enabled while writing the `files` object.
 */
class GistRequestAdapterFactory : JsonAdapter.Factory {
  override fun create(type: Type, annotations: Set<Annotation>, moshi: Moshi): JsonAdapter<*>? {
    if (annotations.isNotEmpty()) return null
    return when (type) {
      GistRequest::class.java ->
        GistRequestExplicitNullAdapter(moshi.adapter(GistFileRequest::class.java))
      UpdateGistRequest::class.java ->
        UpdateGistRequestExplicitNullAdapter(moshi.adapter(GistFileRequest::class.java))
      else -> null
    }
  }

  private class GistRequestExplicitNullAdapter(
    private val fileAdapter: JsonAdapter<GistFileRequest>,
  ) : JsonAdapter<GistRequest>() {

    override fun fromJson(reader: JsonReader): GistRequest {
      var description: String? = null
      var isPublic = false
      val files = linkedMapOf<String, GistFileRequest?>()

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "description" -> description = readNullableString(reader)
          "public" -> {
            if (reader.peek() == JsonReader.Token.NULL) {
              reader.nextNull<Unit>()
              isPublic = false
            } else {
              isPublic = reader.nextBoolean()
            }
          }
          "files" -> readFilesMap(reader, fileAdapter, files)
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
      writeFilesMap(writer, value.files, fileAdapter)
      writer.endObject()
    }
  }

  private class UpdateGistRequestExplicitNullAdapter(
    private val fileAdapter: JsonAdapter<GistFileRequest>,
  ) : JsonAdapter<UpdateGistRequest>() {

    override fun fromJson(reader: JsonReader): UpdateGistRequest {
      var description: String? = null
      val files = linkedMapOf<String, GistFileRequest?>()

      reader.beginObject()
      while (reader.hasNext()) {
        when (reader.nextName()) {
          "description" -> description = readNullableString(reader)
          "files" -> readFilesMap(reader, fileAdapter, files)
          else -> reader.skipValue()
        }
      }
      reader.endObject()
      return UpdateGistRequest(description = description, files = files)
    }

    override fun toJson(writer: JsonWriter, value: UpdateGistRequest?) {
      if (value == null) {
        writer.nullValue()
        return
      }
      writer.beginObject()
      if (value.description != null) {
        writer.name("description")
        writer.value(value.description)
      }
      writeFilesMap(writer, value.files, fileAdapter)
      writer.endObject()
    }
  }

  private companion object {
    fun readNullableString(reader: JsonReader): String? {
      return if (reader.peek() == JsonReader.Token.NULL) {
        reader.nextNull<Unit>()
        null
      } else {
        reader.nextString()
      }
    }

    fun readFilesMap(
      reader: JsonReader,
      fileAdapter: JsonAdapter<GistFileRequest>,
      target: MutableMap<String, GistFileRequest?>,
    ) {
      if (reader.peek() == JsonReader.Token.NULL) {
        reader.nextNull<Unit>()
        return
      }
      reader.beginObject()
      while (reader.hasNext()) {
        val key = reader.nextName()
        if (reader.peek() == JsonReader.Token.NULL) {
          reader.nextNull<Unit>()
          target[key] = null
        } else {
          target[key] = fileAdapter.fromJson(reader)
        }
      }
      reader.endObject()
    }

    fun writeFilesMap(
      writer: JsonWriter,
      files: Map<String, GistFileRequest?>,
      fileAdapter: JsonAdapter<GistFileRequest>,
    ) {
      writer.name("files")
      val previousSerializeNulls = writer.serializeNulls
      writer.serializeNulls = true
      try {
        writer.beginObject()
        files.forEach { (filename, fileReq) ->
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
    }
  }
}
