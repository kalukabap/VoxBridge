package com.example.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.model.HelperModelRole
import com.example.core.model.InstalledModelPack
import com.example.core.model.ModelManifestEntry
import com.example.core.model.ModelPackStatus
import com.example.core.model.SupportedLanguages
import com.example.data.local.InstalledPackDao
import com.example.data.local.InstalledPackEntity
import com.example.engine.tinyasr.TinyAsrManifestRepository
import com.example.engine.tinyasr.TinyAsrNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class PackTransferState(
    val status: ModelPackStatus,
    val progress: Float = 0f,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = -1L,
    val attempt: Int = 1,
    val maxAttempts: Int = 3,
    val stageLabel: String = "",
    val errorMessage: String? = null
)

data class ModelCatalogItemUi(
    val manifest: ModelManifestEntry,
    val installed: InstalledModelPack?,
    val status: ModelPackStatus,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val stageLabel: String = "",
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = -1L
)

class ModelPackManager(
    private val context: Context,
    private val installedPackDao: InstalledPackDao,
    private val manifestRepository: TinyAsrManifestRepository,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build(),
    private val retryDelaysMs: List<Long> = listOf(800L, 2000L, 4000L)
) {
    private val modelsDir: File by lazy {
        File(context.filesDir, "tinyasr/models").apply { mkdirs() }
    }

    private val _catalog = MutableStateFlow<List<ModelManifestEntry>>(
        manifestRepository.defaultCatalog(TinyAsrNativeBridge.libraryVersion())
    )
    val catalog: StateFlow<List<ModelManifestEntry>> = _catalog.asStateFlow()

    private val _activeStatuses = MutableStateFlow<Map<String, PackTransferState>>(emptyMap())
    val activeStatuses: StateFlow<Map<String, PackTransferState>> = _activeStatuses.asStateFlow()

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
        var resolvedPackId: String? = targetEntry?.id
        runCatching {
            val displayName = queryDisplayName(uri) ?: "imported_pack.tzf.gz"
            val matched = targetEntry ?: matchManifestByFileName(displayName)
            val packId = matched?.id ?: sanitizeFileName(
                displayName.removeSuffix(".gz").removeSuffix(".tzf")
            ).ifBlank { "custom_${System.currentTimeMillis()}" }
            resolvedPackId = packId

            val expectedSize = queryFileSize(uri) ?: (matched?.approxSizeBytes ?: -1L)
            setTransferState(
                packId,
                PackTransferState(
                    status = ModelPackStatus.VERIFYING,
                    progress = 0.05f,
                    totalBytes = expectedSize,
                    stageLabel = "Unpacking & verifying $displayName..."
                )
            )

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
            if (tempFile.exists()) tempFile.delete()

            val isGzipped = displayName.endsWith(".gz", ignoreCase = true)
            val digest = MessageDigest.getInstance("SHA-256")
            var writtenBytes = 0L

            try {
                context.contentResolver.openInputStream(uri)?.use { rawIn ->
                    writtenBytes = copyMaybeGunzipped(
                        rawStream = rawIn,
                        hintGzip = isGzipped,
                        destTemp = tempFile,
                        digest = digest,
                        compressedContentLength = expectedSize
                    ) { readCompressed, _ ->
                        val frac = if (expectedSize > 0L) {
                            (readCompressed.toFloat() / expectedSize.toFloat()).coerceIn(0.05f, 0.95f)
                        } else {
                            0.5f
                        }
                        setTransferState(
                            packId,
                            PackTransferState(
                                status = ModelPackStatus.VERIFYING,
                                progress = frac,
                                bytesTransferred = readCompressed,
                                totalBytes = expectedSize,
                                stageLabel = "Unpacking ${(frac * 100).toInt()}%..."
                            )
                        )
                    }
                } ?: error("Cannot open selected document URI.")

                require(writtenBytes > 1024L) {
                    "Imported file is too small ($writtenBytes bytes) to be a valid TinyASR pack or helper model."
                }

                if (destFile.exists()) destFile.delete()
                check(tempFile.renameTo(destFile)) { "Failed saving unpacked model to ${destFile.name}" }
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }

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
            clearTransferState(packId)
            entity.toDomain()
        }.onFailure { err ->
            resolvedPackId?.let { id ->
                setTransferState(
                    id,
                    PackTransferState(
                        status = ModelPackStatus.ERROR,
                        progress = 0f,
                        stageLabel = "Import failed",
                        errorMessage = err.message ?: "Failed importing model pack."
                    )
                )
            }
        }
    }

    /**
     * Downloads a catalog pack (.tzf.gz or helper) with real streaming byte progress,
     * automatic retries with backoff, GZIP unpacking, and SHA-256 verification.
     */
    suspend fun downloadFromCatalog(entry: ModelManifestEntry): Result<InstalledModelPack> =
        withContext(Dispatchers.IO) {
            val maxAttempts = retryDelaysMs.size.coerceAtLeast(1)
            var lastError: Throwable? = null

            for (attemptIdx in 0 until maxAttempts) {
                val attemptNum = attemptIdx + 1
                if (attemptIdx > 0) {
                    val waitMs = retryDelaysMs[attemptIdx - 1]
                    setTransferState(
                        entry.id,
                        PackTransferState(
                            status = ModelPackStatus.DOWNLOADING,
                            progress = 0.02f,
                            attempt = attemptNum,
                            maxAttempts = maxAttempts,
                            stageLabel = "Retrying ($attemptNum/$maxAttempts) after network issue..."
                        )
                    )
                    delay(waitMs)
                }

                val attemptResult = runCatching {
                    setTransferState(
                        entry.id,
                        PackTransferState(
                            status = ModelPackStatus.DOWNLOADING,
                            progress = 0.03f,
                            totalBytes = entry.approxSizeBytes,
                            attempt = attemptNum,
                            maxAttempts = maxAttempts,
                            stageLabel = if (attemptNum > 1) "Connecting (attempt $attemptNum/$maxAttempts)..." else "Connecting..."
                        )
                    )
                    val request = Request.Builder().url(entry.downloadUrl).build()
                    okHttpClient.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "HTTP ${response.code} downloading ${entry.name}" }
                        val body = response.body ?: error("Empty response body")
                        val contentLen = body.contentLength().takeIf { it > 0L } ?: entry.approxSizeBytes
                        val outputFileName = entry.helperRole?.fileName ?: "${sanitizeFileName(entry.id)}.tzf"
                        val destFile = File(modelsDir, outputFileName)
                        val tempFile = File(modelsDir, "$outputFileName.tmp")
                        if (tempFile.exists()) tempFile.delete()
                        val isGzipped = entry.downloadUrl.endsWith(".gz", ignoreCase = true)
                        val digest = MessageDigest.getInstance("SHA-256")

                        try {
                            val writtenBytes = copyMaybeGunzipped(
                                rawStream = body.byteStream(),
                                hintGzip = isGzipped,
                                destTemp = tempFile,
                                digest = digest,
                                compressedContentLength = contentLen
                            ) { readCompressed, _ ->
                                val rawFraction = if (contentLen > 0L) {
                                    (readCompressed.toFloat() / contentLen.toFloat()).coerceIn(0.03f, 0.92f)
                                } else {
                                    0.45f
                                }
                                setTransferState(
                                    entry.id,
                                    PackTransferState(
                                        status = ModelPackStatus.DOWNLOADING,
                                        progress = rawFraction,
                                        bytesTransferred = readCompressed,
                                        totalBytes = contentLen,
                                        attempt = attemptNum,
                                        maxAttempts = maxAttempts,
                                        stageLabel = "Downloading ${(rawFraction * 100).toInt()}% (attempt $attemptNum/$maxAttempts)"
                                    )
                                )
                            }

                            setTransferState(
                                entry.id,
                                PackTransferState(
                                    status = ModelPackStatus.VERIFYING,
                                    progress = 0.95f,
                                    bytesTransferred = contentLen,
                                    totalBytes = contentLen,
                                    attempt = attemptNum,
                                    maxAttempts = maxAttempts,
                                    stageLabel = "Verifying checksum..."
                                )
                            )
                            require(writtenBytes > 1024L) { "Downloaded file appears incomplete ($writtenBytes bytes)." }

                            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                            if (entry.sha256.isNotBlank() && !entry.sha256.equals(shaHex, ignoreCase = true)) {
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
                            clearTransferState(entry.id)
                            entity.toDomain()
                        } catch (t: Throwable) {
                            tempFile.delete()
                            throw t
                        }
                    }
                }

                if (attemptResult.isSuccess) {
                    return@withContext attemptResult
                }
                lastError = attemptResult.exceptionOrNull()
            }

            val finalMsg = lastError?.message ?: "Download failed after $maxAttempts attempts"
            setTransferState(
                entry.id,
                PackTransferState(
                    status = ModelPackStatus.ERROR,
                    progress = 0f,
                    attempt = maxAttempts,
                    maxAttempts = maxAttempts,
                    stageLabel = "Failed after $maxAttempts attempts",
                    errorMessage = finalMsg
                )
            )
            Result.failure(lastError ?: IllegalStateException(finalMsg))
        }

    /**
     * One-tap setup: ensures core helpers (Silero VAD, TinyLID, TinyPAR) + speech packs
     * matching [selectedInputCodes] are downloaded & SHA-256 verified.
     */
    suspend fun setupCoreAndSelectedModels(selectedInputCodes: List<String>): Result<Int> =
        withContext(Dispatchers.IO) {
            val catalogEntries = _catalog.value
            val installed = installedPackDao.getAllPacksOnce()
                .map { it.toDomain() }
                .filter { it.isValid && File(it.localFilePath).exists() }
            val installedIds = installed.map { it.packId }.toSet()
            val normalizedTargets = selectedInputCodes.map(SupportedLanguages::normalizeCode).toSet()

            val neededEntries = buildList {
                // 1. Core helpers first
                catalogEntries.filter { it.isHelper && it.id !in installedIds }.forEach { add(it) }
                // 2. Packs covering selected input languages
                val covered = installed.filter { !it.isHelper }.flatMap { it.languages }.toSet()
                val remaining = normalizedTargets - covered
                remaining.forEach { lang ->
                    val match = catalogEntries.firstOrNull { !it.isHelper && lang in it.languages }
                    if (match != null && match.id !in installedIds && none { it.id == match.id }) {
                        add(match)
                    }
                }
            }

            if (neededEntries.isEmpty()) return@withContext Result.success(0)

            var successCount = 0
            var firstFailure: Throwable? = null
            for (entry in neededEntries) {
                val res = downloadFromCatalog(entry)
                if (res.isSuccess) {
                    successCount++
                } else if (firstFailure == null) {
                    firstFailure = res.exceptionOrNull()
                }
            }
            if (firstFailure != null && successCount == 0) {
                Result.failure(firstFailure)
            } else {
                Result.success(successCount)
            }
        }

    fun dismissError(packId: String) {
        _activeStatuses.update { current ->
            val existing = current[packId]
            if (existing?.status == ModelPackStatus.ERROR) current - packId else current
        }
    }

    suspend fun deletePack(pack: InstalledModelPack) = withContext(Dispatchers.IO) {
        runCatching { File(pack.localFilePath).delete() }
        installedPackDao.deletePack(pack.packId)
        clearTransferState(pack.packId)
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
        digest: MessageDigest,
        compressedContentLength: Long = -1L,
        onProgress: (bytesReadCompressed: Long, bytesWrittenUncompressed: Long) -> Unit = { _, _ -> }
    ): Long {
        val countingRaw = CountingInputStream(rawStream)
        val buffered = BufferedInputStream(countingRaw, 32 * 1024)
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

        var totalWritten = 0L
        var lastReportedAt = 0L
        FileOutputStream(destTemp).use { out ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = source.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                digest.update(buf, 0, n)
                totalWritten += n
                val readCompressed = countingRaw.bytesRead
                val step = if (compressedContentLength > 0L) (compressedContentLength / 25L).coerceAtLeast(16_384L) else 32_768L
                if (readCompressed - lastReportedAt >= step || totalWritten == n.toLong()) {
                    lastReportedAt = readCompressed
                    onProgress(readCompressed, totalWritten)
                }
            }
            out.flush()
        }
        onProgress(countingRaw.bytesRead, totalWritten)
        return totalWritten
    }

    private class CountingInputStream(delegate: InputStream) : FilterInputStream(delegate) {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) bytesRead += n
            return n
        }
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

    private fun queryFileSize(uri: Uri): Long? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) {
                        val size = cursor.getLong(idx)
                        if (size > 0L) return size
                    }
                }
            }
        return uri.path?.let { File(it).takeIf(File::exists)?.length() }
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

    private fun setTransferState(id: String, state: PackTransferState) {
        _activeStatuses.update { it + (id to state) }
    }

    private fun clearTransferState(id: String) {
        _activeStatuses.update { it - id }
    }
}
