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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build(),
    private val retryDelaysMs: List<Long> = listOf(800L, 2000L, 4000L)
) {
    private val modelsDir: File by lazy {
        File(context.filesDir, "tinyasr/models").apply { mkdirs() }
    }

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val activeTempFiles = ConcurrentHashMap<String, File>()

    private val _catalog = MutableStateFlow<List<ModelManifestEntry>>(
        manifestRepository.defaultCatalog(TinyAsrNativeBridge.libraryVersion())
    )
    val catalog: StateFlow<List<ModelManifestEntry>> = _catalog.asStateFlow()

    private val _catalogStatus = MutableStateFlow(
        "Official models.json mirror (${_catalog.value.size} packs, runtime v${TinyAsrNativeBridge.libraryVersion()})"
    )
    val catalogStatus: StateFlow<String> = _catalogStatus.asStateFlow()

    private val _activeStatuses = MutableStateFlow<Map<String, PackTransferState>>(emptyMap())
    val activeStatuses: StateFlow<Map<String, PackTransferState>> = _activeStatuses.asStateFlow()

    val installedPacks: Flow<List<InstalledModelPack>> =
        installedPackDao.observeAllPacks().map { list -> list.map { it.toDomain() } }

    suspend fun syncRemoteManifest(): Result<Int> {
        val libVersion = TinyAsrNativeBridge.libraryVersion()
        _catalogStatus.value = "Syncing official HuggingFace models.json..."
        val result = manifestRepository.fetchRemoteCatalog(libVersion)
        result.onSuccess { entries ->
            _catalog.value = entries
            _catalogStatus.value = "Synced ${entries.size} official packs (runtime v$libVersion)"
        }.onFailure { err ->
            _catalogStatus.value = "Using offline mirror (${err.message ?: "network unavailable"})"
        }
        return result.map { it.size }
    }

    fun cancelDownload(packId: String) {
        activeCalls.remove(packId)?.cancel()
        activeJobs.remove(packId)?.cancel()
        activeTempFiles.remove(packId)?.delete()
        cleanupTempFiles(packId)
        clearTransferState(packId)
    }

    suspend fun getValidInstalledPacksOnce(): List<InstalledModelPack> = withContext(Dispatchers.IO) {
        installedPackDao.getAllPacksOnce()
            .map { it.toDomain() }
            .filter { it.isValid && File(it.localFilePath).let { f -> f.exists() && f.length() > 1024L } }
    }

    suspend fun getHelperFile(role: HelperModelRole): File? = withContext(Dispatchers.IO) {
        val installed = getValidInstalledPacksOnce()
            .firstOrNull { it.helperRole == role }
            ?: return@withContext null
        File(installed.localFilePath).takeIf { it.exists() && it.length() > 1024L }
    }

    suspend fun findSpeechPackForLanguage(languageCode: String): InstalledModelPack? =
        withContext(Dispatchers.IO) {
            val normalized = SupportedLanguages.normalizeCode(languageCode)
            val base = SupportedLanguages.baseLanguageCode(normalized)
            val speechPacks = getValidInstalledPacksOnce().filter { !it.isHelper }
            speechPacks.firstOrNull { pack ->
                pack.languages.any { SupportedLanguages.normalizeCode(it).equals(normalized, ignoreCase = true) }
            } ?: speechPacks.firstOrNull { pack ->
                pack.languages.any { SupportedLanguages.baseLanguageCode(it) == base }
            }
        }

    /**
     * Imports a user-picked .tzf.gz / .tzf / helper model via Android's Document Picker (SAF).
     * Gunzips .gz streams into app-private storage, validates integrity/non-empty header,
     * computes SHA-256, and atomically installs without disturbing existing valid models.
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
                else -> matched?.unpackedFileName ?: "${sanitizeFileName(packId)}.tzf"
            }

            val destFile = File(modelsDir, outputFileName)
            val tempFile = File(modelsDir, "$outputFileName.tmp")
            tempFile.delete()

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

                atomicReplaceFile(tempFile, destFile)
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
     * Downloads a catalog pack (.tzf.gz or helper) with HTTPS redirects, real streaming progress,
     * cancellation, transient retry backoff, HTTP 404 catalog refresh (without retrying broken 404 URLs),
     * gzip decompression integrity check, SHA-256 verification, and atomic file replacement.
     */
    suspend fun downloadFromCatalog(entry: ModelManifestEntry): Result<InstalledModelPack> =
        withContext(Dispatchers.IO) {
            val trackingId = entry.id
            var currentEntry = entry
            activeJobs[trackingId] = coroutineContext.job
            val maxAttempts = retryDelaysMs.size.coerceAtLeast(1)
            var refreshedOn404 = false
            var lastError: Throwable? = null

            try {
                var attemptIdx = 0
                while (attemptIdx < maxAttempts) {
                    val attemptNum = attemptIdx + 1
                    if (attemptIdx > 0) {
                        val waitMs = retryDelaysMs[(attemptIdx - 1).coerceAtMost(retryDelaysMs.lastIndex)]
                        setTransferState(
                            trackingId,
                            PackTransferState(
                                status = ModelPackStatus.DOWNLOADING,
                                progress = 0.02f,
                                attempt = attemptNum,
                                maxAttempts = maxAttempts,
                                stageLabel = "Retrying ($attemptNum/$maxAttempts) after transient error..."
                            )
                        )
                        delay(waitMs)
                    }

                    val outputFileName = currentEntry.helperRole?.fileName ?: currentEntry.unpackedFileName
                    val destFile = File(modelsDir, outputFileName)
                    val tempFile = File(modelsDir, "$outputFileName.tmp")
                    tempFile.delete()
                    activeTempFiles[trackingId] = tempFile

                    try {
                        setTransferState(
                            trackingId,
                            PackTransferState(
                                status = ModelPackStatus.DOWNLOADING,
                                progress = 0.03f,
                                totalBytes = currentEntry.approxSizeBytes,
                                attempt = attemptNum,
                                maxAttempts = maxAttempts,
                                stageLabel = if (attemptNum > 1) {
                                    "Connecting (attempt $attemptNum/$maxAttempts)..."
                                } else {
                                    "Downloading ${currentEntry.fileName}..."
                                }
                            )
                        )

                        val request = Request.Builder()
                            .url(currentEntry.downloadUrl)
                            .header("Accept", "*/*")
                            .header("User-Agent", "VoxBridge-Android/1.0")
                            .build()
                        val call = okHttpClient.newCall(request)
                        activeCalls[trackingId] = call

                        call.execute().use { response ->
                            if (!response.isSuccessful) {
                                throw HttpStatusException(
                                    response.code,
                                    "HTTP ${response.code} downloading ${currentEntry.fileName}"
                                )
                            }
                            val body = response.body ?: throw IOException("Empty response body")
                            val contentLen = body.contentLength().takeIf { it > 0L } ?: currentEntry.approxSizeBytes
                            val isGzipped = currentEntry.downloadUrl.endsWith(".gz", ignoreCase = true)
                            val digest = MessageDigest.getInstance("SHA-256")

                            val writtenBytes = copyMaybeGunzipped(
                                rawStream = body.byteStream(),
                                hintGzip = isGzipped,
                                destTemp = tempFile,
                                digest = digest,
                                compressedContentLength = contentLen,
                                cancelCheck = { call.isCanceled() }
                            ) { readCompressed, _ ->
                                val rawFraction = if (contentLen > 0L) {
                                    (readCompressed.toFloat() / contentLen.toFloat()).coerceIn(0.03f, 0.92f)
                                } else {
                                    0.45f
                                }
                                setTransferState(
                                    trackingId,
                                    PackTransferState(
                                        status = ModelPackStatus.DOWNLOADING,
                                        progress = rawFraction,
                                        bytesTransferred = readCompressed,
                                        totalBytes = contentLen,
                                        attempt = attemptNum,
                                        maxAttempts = maxAttempts,
                                        stageLabel = "Downloading ${currentEntry.fileName} (${(rawFraction * 100).toInt()}%)"
                                    )
                                )
                            }

                            setTransferState(
                                trackingId,
                                PackTransferState(
                                    status = ModelPackStatus.VERIFYING,
                                    progress = 0.95f,
                                    bytesTransferred = contentLen,
                                    totalBytes = contentLen,
                                    attempt = attemptNum,
                                    maxAttempts = maxAttempts,
                                    stageLabel = "Verifying integrity..."
                                )
                            )
                            val minBytes = if (currentEntry.isHelper) 8_192L else 65_536L
                            require(writtenBytes >= minBytes) {
                                "Unpacked file appears incomplete ($writtenBytes bytes)."
                            }

                            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                            if (currentEntry.sha256.isNotBlank() && !currentEntry.sha256.equals(shaHex, ignoreCase = true)) {
                                error("SHA-256 checksum mismatch for ${currentEntry.name}")
                            }

                            atomicReplaceFile(tempFile, destFile)

                            val entity = InstalledPackEntity(
                                packId = currentEntry.id,
                                name = currentEntry.name,
                                languagesCsv = currentEntry.languages.joinToString(","),
                                localFilePath = destFile.absolutePath,
                                sizeBytes = writtenBytes,
                                version = currentEntry.version,
                                sha256 = shaHex,
                                installedAtMillis = System.currentTimeMillis(),
                                isHelper = currentEntry.isHelper,
                                helperRoleName = currentEntry.helperRoleName,
                                isValid = true
                            )
                            installedPackDao.upsertPack(entity)
                            clearTransferState(trackingId)
                            return@withContext Result.success(entity.toDomain())
                        }
                    } catch (ce: CancellationException) {
                        tempFile.delete()
                        clearTransferState(trackingId)
                        throw ce
                    } catch (httpEx: HttpStatusException) {
                        tempFile.delete()
                        lastError = httpEx
                        if (httpEx.code == 404 && !refreshedOn404) {
                            refreshedOn404 = true
                            setTransferState(
                                trackingId,
                                PackTransferState(
                                    status = ModelPackStatus.DOWNLOADING,
                                    progress = 0.02f,
                                    attempt = 1,
                                    maxAttempts = maxAttempts,
                                    stageLabel = "HTTP 404 — refreshing official models.json..."
                                )
                            )
                            val refreshed = manifestRepository
                                .fetchRemoteCatalog(TinyAsrNativeBridge.libraryVersion())
                                .getOrNull()
                            if (refreshed != null) {
                                _catalog.value = refreshed
                                _catalogStatus.value = "Refreshed official models.json (${refreshed.size} packs)"
                                val updated = findMatchingEntry(refreshed, currentEntry)
                                if (updated != null && updated.downloadUrl != currentEntry.downloadUrl) {
                                    currentEntry = updated
                                    attemptIdx = 0
                                    continue
                                }
                            }
                            // Never loop retries on a confirmed 404 URL
                            break
                        } else if (httpEx.code in listOf(400, 401, 403, 404, 410)) {
                            break
                        }
                    } catch (t: Throwable) {
                        tempFile.delete()
                        lastError = t
                    } finally {
                        activeCalls.remove(trackingId)
                        activeTempFiles.remove(trackingId)
                    }
                    attemptIdx++
                }

                val finalMsg = lastError?.message ?: "Download failed after $maxAttempts attempts"
                setTransferState(
                    trackingId,
                    PackTransferState(
                        status = ModelPackStatus.ERROR,
                        progress = 0f,
                        attempt = maxAttempts,
                        maxAttempts = maxAttempts,
                        stageLabel = if (lastError is HttpStatusException && lastError.code == 404) {
                            "HTTP 404 (catalog refreshed)"
                        } else {
                            "Download failed"
                        },
                        errorMessage = finalMsg
                    )
                )
                Result.failure(lastError ?: IllegalStateException(finalMsg))
            } finally {
                activeJobs.remove(trackingId)
                activeCalls.remove(trackingId)
                activeTempFiles.remove(trackingId)
            }
        }

    private fun findMatchingEntry(
        entries: List<ModelManifestEntry>,
        previous: ModelManifestEntry
    ): ModelManifestEntry? {
        if (previous.isHelper && previous.helperRoleName != null) {
            entries.firstOrNull { it.helperRoleName == previous.helperRoleName }?.let { return it }
        }
        entries.firstOrNull { it.id == previous.id }?.let { return it }
        val prevLangs = previous.languages.map(SupportedLanguages::normalizeCode).toSet()
        if (prevLangs.isNotEmpty()) {
            return entries.firstOrNull { candidate ->
                val candLangs = candidate.languages.map(SupportedLanguages::normalizeCode).toSet()
                candLangs.intersect(prevLangs).isNotEmpty()
            }
        }
        return null
    }

    /**
     * One-tap setup: refreshes official models.json when online, then ensures core helpers
     * (Silero VAD, TinyLID, TinyPAR) + speech packs matching [selectedInputCodes] are installed.
     */
    suspend fun setupCoreAndSelectedModels(selectedInputCodes: List<String>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching { syncRemoteManifest() }
            val catalogEntries = _catalog.value
            val installed = getValidInstalledPacksOnce()
            val installedIds = installed.map { it.packId }.toSet()
            val normalizedTargets = selectedInputCodes.map(SupportedLanguages::normalizeCode).toSet()

            val neededEntries = buildList {
                catalogEntries.filter { it.isHelper && it.id !in installedIds }.forEach { add(it) }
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
        cancelDownload(pack.packId)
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
        cancelCheck: () -> Boolean = { false },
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
                if (cancelCheck()) {
                    throw CancellationException("Download cancelled")
                }
                val n = source.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                digest.update(buf, 0, n)
                totalWritten += n
                val readCompressed = countingRaw.bytesRead
                val step = if (compressedContentLength > 0L) {
                    (compressedContentLength / 25L).coerceAtLeast(16_384L)
                } else {
                    32_768L
                }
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

    private fun atomicReplaceFile(source: File, target: File) {
        target.parentFile?.mkdirs()
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Throwable) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun cleanupTempFiles(packId: String) {
        modelsDir.listFiles { _, name ->
            name.startsWith(sanitizeFileName(packId)) && name.endsWith(".tmp")
        }?.forEach { it.delete() }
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

    class HttpStatusException(val code: Int, message: String) : IOException(message)
}
