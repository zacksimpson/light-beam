package com.zacksimpson.beam

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.InputStream
import java.util.concurrent.TimeUnit

enum class BeamMediaKind {
    IMAGE,
    VIDEO,
}

@Serializable
private data class CreateUploadRequest(
    val kind: String,
    val sizeBytes: Long,
)

@Serializable
data class CreateUploadResponse(
    val uploadUrl: String,
    // null from a server that predates link previews
    val previewUploadUrl: String? = null,
    val shareUrl: String,
    val expiresAtEpochSeconds: Long,
    val token: String,
)

@Serializable
data class UploadSummary(
    val token: String,
    val sizeBytes: Long,
    val expiresAtEpochSeconds: Long,
    val shareUrl: String,
)

@Serializable
private data class ListUploadsResponse(val uploads: List<UploadSummary>)

@Serializable
private data class AdjustExpiryRequest(val expiresInHours: Double)

@Serializable
private data class AdjustExpiryResponse(val expiresAtEpochSeconds: Long)

@Serializable
private data class PutSettingsRequest(val pageTitle: String)

class BeamApiException(message: String) : Exception(message)

/**
 * talks to a self-hosted Beam server (see /server in this repo). there is no
 * Beam-operated service anywhere: [serverBaseUrl] and [uploadSecret] come from
 * whatever the person building this tool configured in their own
 * local.properties, pointing at their own deployment.
 */
class BeamApi(
    private val serverBaseUrl: String,
    private val uploadSecret: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build()

    val isConfigured: Boolean get() = serverBaseUrl.isNotBlank()

    suspend fun createUpload(kind: BeamMediaKind, sizeBytes: Long): CreateUploadResponse =
        withContext(Dispatchers.IO) {
            if (!isConfigured) {
                throw BeamApiException("No server configured yet. See the Beam README.")
            }
            val kindValue = if (kind == BeamMediaKind.VIDEO) "video" else "image"
            val requestJson = json.encodeToString(
                CreateUploadRequest.serializer(),
                CreateUploadRequest(kindValue, sizeBytes),
            )
            val request = Request.Builder()
                .url("$serverBaseUrl/uploads")
                .addHeader("Authorization", "Bearer $uploadSecret")
                .post(requestJson.toRequestBody("application/json".toMediaType()))
                .build()
            val body = execute(request)
            json.decodeFromString(CreateUploadResponse.serializer(), body)
        }

    /**
     * puts [input] straight to a presigned upload URL, reporting bytes sent as it
     * goes. [input] must already be open; this does not close it.
     */
    suspend fun uploadStream(
        uploadUrl: String,
        contentType: String,
        sizeBytes: Long,
        input: InputStream,
        onProgress: (bytesSent: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val requestBody = object : RequestBody() {
            override fun contentType() = contentType.toMediaType()
            override fun contentLength() = sizeBytes

            override fun writeTo(sink: BufferedSink) {
                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var sent = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    sent += read
                    onProgress(sent)
                }
            }
        }
        val request = Request.Builder().url(uploadUrl).put(requestBody).build()
        execute(request)
        Unit
    }

    /** puts the small preview jpeg to its presigned url (see BeamPreview.kt). */
    suspend fun uploadPreview(uploadUrl: String, jpeg: ByteArray) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(uploadUrl)
            .put(jpeg.toRequestBody("image/jpeg".toMediaType()))
            .build()
        execute(request)
        Unit
    }

    suspend fun listUploads(): List<UploadSummary> = withContext(Dispatchers.IO) {
        if (!isConfigured) throw BeamApiException("No server configured yet. See the Beam README.")
        val request = Request.Builder()
            .url("$serverBaseUrl/uploads")
            .addHeader("Authorization", "Bearer $uploadSecret")
            .get()
            .build()
        json.decodeFromString(ListUploadsResponse.serializer(), execute(request)).uploads
    }

    suspend fun deleteUpload(token: String) = withContext(Dispatchers.IO) {
        if (!isConfigured) throw BeamApiException("No server configured yet. See the Beam README.")
        val request = Request.Builder()
            .url("$serverBaseUrl/uploads/$token")
            .addHeader("Authorization", "Bearer $uploadSecret")
            .delete()
            .build()
        execute(request)
        Unit
    }

    suspend fun adjustExpiry(token: String, expiresInHours: Double): Long = withContext(Dispatchers.IO) {
        if (!isConfigured) throw BeamApiException("No server configured yet. See the Beam README.")
        val requestJson = json.encodeToString(
            AdjustExpiryRequest.serializer(),
            AdjustExpiryRequest(expiresInHours),
        )
        val request = Request.Builder()
            .url("$serverBaseUrl/uploads/$token")
            .addHeader("Authorization", "Bearer $uploadSecret")
            .patch(requestJson.toRequestBody("application/json".toMediaType()))
            .build()
        json.decodeFromString(AdjustExpiryResponse.serializer(), execute(request)).expiresAtEpochSeconds
    }

    suspend fun putPageTitle(pageTitle: String) = withContext(Dispatchers.IO) {
        if (!isConfigured) throw BeamApiException("No server configured yet. See the Beam README.")
        val requestJson = json.encodeToString(PutSettingsRequest.serializer(), PutSettingsRequest(pageTitle))
        val request = Request.Builder()
            .url("$serverBaseUrl/settings")
            .addHeader("Authorization", "Bearer $uploadSecret")
            .put(requestJson.toRequestBody("application/json".toMediaType()))
            .build()
        execute(request)
        Unit
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                throw BeamApiException("HTTP ${response.code}${text.take(300).let { if (it.isNotBlank()) ": $it" else "" }}")
            }
            return text
        }
    }

    private companion object {
        const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
