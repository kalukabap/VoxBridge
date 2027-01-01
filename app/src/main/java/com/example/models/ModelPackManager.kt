package com.example.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.data.local.InstalledPackDao
import com.example.data.local.InstalledPackEntity
import com.example.engine.tinyasr.TinyAsrManifestRepository
import com.example.engine.tinyasr.TinyAsrNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class ModelCatalogItemUi(
    val manifest: ModelManifestEntry,
    val installed: InstalledModelPack?,
    val status: ModelPackStatus,
    val progress: Float = 0f,
    val errorMessage: String? = null
)

class ModelPackManager(
    private val context: Context,
    private val installedPackDao: InstalledPackDao,
    private val manifestRepository: TinyAsrManifestRepository,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val modelsDir: File by lazy {
        File(context.filesDir, "tinyasr/models").apply { mkdirs() }
    }

    private val _catalog = MutableStateFlow<List<ModelManifestEntry>>(
        manifestRepository.defaultCatalog(TinyAsrNativeBridge.libraryVersion())
    )
    val catalog: StateFlow<List<ModelManifestEntry>> = _catalog.asStateFlow()

    private val _activeStatuses = MutableStateFlow<Map<String, Pair<ModelPackStatus, Float>>>(emptyMap())
    val activeStatuses: StateFlow<Map<String, Pair<ModelPackStatus, Float>>> = _activeStatuses.asStateFlow()

    val installedPacks: Flow<List<InstalledModelPack>> =
        installedPackDao.observeAllPacks().map { list -> list.map { it.toDomain() } }

    suspend fun syncRemoteManifest(): Result<Int> {
        val result = manifestRepository.fetchRemoteCatalog(TinyAsrNativeBridge.libraryVersion())
        result.onSuccess { entries -> _catalog.value = entries }
        return result.map { it.size }
    }

    /**
     * Imports a user-picked .tzf.gz / .tzf / helper model via Android's Document Picker (SAF).
     * Gunzips .gz streams into app-private storage, validates integrity/non-empty header,
     * computes SHA-256, and registers the pack in Room.
     */
    suspend fun importFromDocumentUri(
        uri: Uri,
        targetEntry: ModelManifestEntry? = null
    ): Result<InstalledModelPack> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(uri) ?: "imported_pack.tzf.gz"
            val matched = targetEntry ?: matchManifestByFileName(displayName)
            val packId = matched?.id ?: sanitizeFileName(
                displayName.removeSuffix(".gz").removeSuffix(".tzf")
            ).ifBlank { "custom_${System.currentTimeMillis()}" }

            setPackProgress(packId, ModelPackStatus.VERIFYING, 0.2f)

            val outputFileName = when {
                matched?.helperRole != null -> matched.helperRole!!.fileName
                displayName.endsWith(".onnx.gz", ignoreCase = true) ||
                    displayName.endsWith(".onnx", ignoreCase = true) -> HelperModelRole.SILERO_VAD.fileName
                displayName.endsWith(".bin.gz", ignoreCase = true) ||
                    displayName.endsWith(".bin", ignoreCase = true) -> HelperModelRole.TINYLID.fileName
                displayName.endsWith(".tpar.gz", ignoreCase = true) ||
                    displayName.endsWith(".tpar", ignoreCase = true) -> HelperModelRole.TINYPAR.fileName
                else -> "${sanitizeFileName(packId)}.tzf"
            }

            val destFile = File(modelsDir, outputFileName)
            val tempFile = File(modelsDir, "$outputFileName.tmp")

            val isGzipped = displayName.endsWith(".gz", ignoreCase = true)
            val digest = MessageDigest.getInstance("SHA-256")
            var writtenBytes = 0L

            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                writtenBytes = copyMaybeGunzipped(rawIn, isGzipped, tempFile, digest)
            } ?: error("Cannot open selected document URI.")

            require(writtenBytes > 1024L) {
                "Imported file is too small ($writtenBytes bytes) to be a valid TinyASR pack or helper model."
            }

            if (destFile.exists()) destFile.delete()
            check(tempFile.renameTo(destFile)) { "Failed saving unpacked model to ${destFile.name}" }

            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val entity = InstalledPackEntity(
                packId = packId,
                name = matched?.name ?: displayName.removeSuffix(".gz"),
                languagesCsv = (matched?.languages ?: inferLanguagesFromName(displayName)).joinToString(","),
                localFilePath = destFile.absolutePath,
                sizeBytes = writtenBytes,
                version = matched?.version ?: TinyAsrNativeBridge.libraryVersion(),
                sha256 = shaHex,
                installedAtMillis = System.currentTimeMillis(),
                isHelper = matched?.isHelper ?: isHelperFileName(outputFileName),
                helperRoleName = matched?.helperRoleName ?: inferHelperRole(outputFileName)?.name,
                isValid = true
            )
            installedPackDao.upsertPack(entity)
            clearPackProgress(packId)
            entity.toDomain()
        }.onFailure { err ->
            targetEntry?.id?.let { clearPackProgress(it) }
        }
    }

    suspend fun downloadFromCatalog(entry: ModelManifestEntry): Result<InstalledModelPack> =
        withContext(Dispatchers.IO) {
            runCatching {
                setPackProgress(entry.id, ModelPackStatus.DOWNLOADING, 0.05f)
                val request = Request.Builder().url(entry.downloadUrl).build()
                okHttpClient.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                    val body = response.body ?: error("Empty response body")
                    val outputFileName = entry.helperRole?.fileName ?: "${sanitizeFileName(entry.id)}.tzf"
                    val destFile = File(modelsDir, outputFileName)
                    val tempFile = File(modelsDir, "$outputFileName.tmp")
                    val isGzipped = entry.downloadUrl.endsWith(".gz", ignoreCase = true)
                    val digest = MessageDigest.getInstance("SHA-256")

                    setPackProgress(entry.id, ModelPackStatus.VERIFYING, 0.6f)
                    val writtenBytes = copyMaybeGunzipped(body.byteStream(), isGzipped, tempFile, digest)
                    require(writtenBytes > 1024L) { "Downloaded file appears incomplete ($writtenBytes bytes)." }

                    val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                    if (entry.sha256.isNotBlank() && !entry.sha256.equals(shaHex, ignoreCase = true)) {
                        tempFile.delete()
                        error("SHA-256 checksum mismatch for ${entry.name}")
                    }
                    if (destFile.exists()) destFile.delete()
                    check(tempFile.renameTo(destFile)) { "Failed finalizing ${destFile.name}" }

                    val entity = InstalledPackEntity(
                        packId = entry.id,
                        name = entry.name,
                        languagesCsv = entry.languages.joinToString(","),
                        localFilePath = destFile.absolutePath,
                        sizeBytes = writtenBytes,
                        version = entry.version,
                        sha256 = shaHex,
                        installedAtMillis = System.currentTimeMillis(),
                        isHelper = entry.isHelper,
                        helperRoleName = entry.helperRoleName,
                        isValid = true
                    )
                    installedPackDao.upsertPack(entity)
                    clearPackProgress(entry.id)
                    entity.toDomain()
                }
            }.also {
                if (it.isFailure) clearPackProgress(entry.id)
            }
        }

    suspend fun deletePack(pack: InstalledModelPack) = withContext(Dispatchers.IO) {
        runCatching { File(pack.localFilePath).delete() }
        installedPackDao.deletePack(pack.packId)
    }

    suspend fun validatePack(pack: InstalledModelPack): Boolean = withContext(Dispatchers.IO) {
        val file = File(pack.localFilePath)
        val valid = file.exists() && file.length() > 1024L
        if (valid != pack.isValid) {
            installedPackDao.upsertPack(
                InstalledPackEntity(
                    packId = pack.packId,
                    name = pack.name,
                    languagesCsv = pack.languages.joinToString(","),
                    localFilePath = pack.localFilePath,
                    sizeBytes = if (file.exists()) file.length() else 0L,
                    version = pack.version,
                    sha256 = pack.sha256,
                    installedAtMillis = pack.installedAtMillis,
                    isHelper = pack.isHelper,
                    helperRoleName = pack.helperRole?.name,
                    isValid = valid
                )
            )
        }
        valid
    }

    private fun copyMaybeGunzipped(
        rawStream: InputStream,
        hintGzip: Boolean,
        destTemp: File,
        digest: MessageDigest
    ): Long {
        val buffered = BufferedInputStream(rawStream, 32 * 1024)
        buffered.mark(4)
        val magic = ByteArray(2)
        val readMagic = buffered.read(magic)
        buffered.reset()
        val hasGzipHeader = readMagic == 2 && magic[0] == 0x1f.toByte() && magic[1] == 0x8b.toByte()

        val source: InputStream = if (hasGzipHeader || hintGzip) {
            GZIPInputStream(buffered, 32 * 1024)
        } else {
            buffered
        }

        var total = 0L
        FileOutputStream(destTemp).use { out ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = source.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                digest.update(buf, 0, n)
                total += n
            }
            out.flush()
        }
        return total
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun matchManifestByFileName(fileName: String): ModelManifestEntry? {
        val lower = fileName.lowercase()
        val stem = lower.removeSuffix(".gz").removeSuffix(".tzf")
        return _catalog.value.firstOrNull { entry ->
            entry.id.lowercase() == stem ||
                entry.downloadUrl.substringAfterLast('/').lowercase() == lower ||
                (entry.helperRole != null && lower.contains(entry.helperRole!!.fileName.substringBefore('.')))
        }
    }

    private fun inferLanguagesFromName(fileName: String): List<String> {
        val stem = fileName.lowercase().removeSuffix(".gz").removeSuffix(".tzf")
        return stem.split('-', '_').filter { it.length in 2..3 }
    }

    private fun isHelperFileName(name: String): Boolean =
        inferHelperRole(name) != null

    private fun inferHelperRole(name: String): HelperModelRole? = when {
        name.contains("vad", ignoreCase = true) -> HelperModelRole.SILERO_VAD
        name.contains("lid", ignoreCase = true) -> HelperModelRole.TINYLID
        name.contains("par", ignoreCase = true) -> HelperModelRole.TINYPAR
        else -> null
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.')

    private fun setPackProgress(id: String, status: ModelPackStatus, progress: Float) {
        _activeStatuses.update { it + (id to (status to progress)) }
    }

    private fun clearPackProgress(id: String) {
        _activeStatuses.update { it - id }
    }
}
