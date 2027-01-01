package com.example

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.engine.AudioCaptureEngine
import com.example.core.engine.CapturedUtterance
import com.example.core.engine.LanguageDetectionResult
import com.example.core.engine.RecognitionOutcome
import com.example.core.engine.SpeechRecognitionEngine
import com.example.core.engine.TranslationEngine
import com.example.core.engine.TranslationModelInfo
import com.example.core.model.AudioLevelFrame
import com.example.core.model.EngineRuntimeState
import com.example.core.model.FloatingMicMode
import com.example.core.model.ModelManifestEntry
import com.example.core.model.PerformanceProfile
import com.example.core.model.SupportedLanguages
import com.example.core.model.TranscriptSegment
import com.example.data.local.SettingsRepository
import com.example.data.local.VoxBridgeDatabase
import com.example.engine.mlkit.MlKitTranslationEngine
import com.example.engine.tinyasr.TinyAsrManifestRepository
import com.example.ime.ImeTextBridge
import com.example.ime.InsertOutcome
import com.example.models.ModelPackManager
import com.example.permissions.PermissionCenter
import com.example.ui.components.LanguageRouteSelector
import com.example.ui.theme.VoxBridgeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoxBridgeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: VoxBridgeDatabase

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, VoxBridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `importing tzf gz unpacks validates sha256 persists to room and deletes cleanly`() = runBlocking {
        val tempGz = File(app.cacheDir, "bn.tzf.gz")
        val payload = ByteArray(4096) { idx -> (idx % 127).toByte() }
        GZIPOutputStream(FileOutputStream(tempGz)).use { gz ->
            gz.write(payload)
        }

        val manager = ModelPackManager(
            context = app,
            installedPackDao = db.installedPackDao(),
            manifestRepository = TinyAsrManifestRepository()
        )
        val result = manager.importFromDocumentUri(Uri.fromFile(tempGz))
        assertTrue("Expected import success: ${result.exceptionOrNull()}", result.isSuccess)

        val pack = result.getOrThrow()
        assertEquals("bn", pack.packId)
        assertEquals(payload.size.toLong(), pack.sizeBytes)
        assertTrue(pack.isValid)
        assertTrue(File(pack.localFilePath).exists())
        assertTrue(pack.sha256.length == 64)

        val stored = db.installedPackDao().getAllPacksOnce()
        assertEquals(1, stored.size)

        manager.deletePack(pack)
        assertFalse(File(pack.localFilePath).exists())
        assertTrue(db.installedPackDao().getAllPacksOnce().isEmpty())
    }

    @Test
    fun `downloadFromCatalog retries transient failure verifies sha256 and persists unpacked pack`() = runBlocking {
        val rawPayload = ByteArray(4096) { idx -> ((idx * 7) % 251).toByte() }
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(rawPayload)
            .joinToString("") { "%02x".format(it) }
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(rawPayload) }
        val gzBytes = gzOut.toByteArray()

        var attempts = 0
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                attempts++
                if (attempts == 1) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("retry me".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(gzBytes.toResponseBody("application/gzip".toMediaType()))
                        .build()
                }
            }
            .build()

        val manager = ModelPackManager(
            context = app,
            installedPackDao = db.installedPackDao(),
            manifestRepository = TinyAsrManifestRepository(),
            okHttpClient = client,
            retryDelaysMs = listOf(10L, 10L)
        )

        val entry = ModelManifestEntry(
            id = "bn",
            name = "Bengali Pack",
            languages = listOf("bn"),
            downloadUrl = "https://example.invalid/models/bn.tzf.gz",
            version = 10,
            approxSizeBytes = gzBytes.size.toLong(),
            sha256 = expectedSha
        )

        val result = manager.downloadFromCatalog(entry)
        assertTrue("Expected retry download success: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(2, attempts)

        val installed = result.getOrThrow()
        assertEquals(expectedSha, installed.sha256)
        assertEquals(rawPayload.size.toLong(), installed.sizeBytes)
        assertTrue(File(installed.localFilePath).exists())
        assertTrue(manager.activeStatuses.value.isEmpty())
    }

    @Test
    fun `mlkit engine exposes full supported language catalog including bn zh ja hi ur mr en`() {
        val mlkit = MlKitTranslationEngine()
        val codes = mlkit.supportedLanguageCodes.toSet()
        assertTrue("Expected > 45 ML Kit languages, got ${codes.size}", codes.size > 45)
        assertTrue(listOf("bn", "zh", "ja", "hi", "ur", "mr", "en").all { it in codes })
        assertTrue(mlkit.modelStates.value.keys.containsAll(listOf("bn", "zh", "ja", "hi", "ur", "mr", "en")))
    }

    @Test
    fun `input language changes and sequential bn hi en speech produces fixed zh translation offline`() = runBlocking {
        val settingsRepo = SettingsRepository(app)
        settingsRepo.setInputLanguages(listOf("bn", "hi", "en"))
        settingsRepo.setFixedTargetLanguage("zh")
        settingsRepo.setEnableTranslation(true)

        val saved = settingsRepo.settings.first()
        assertEquals(listOf("bn", "hi", "en"), saved.selectedInputLanguages)
        assertEquals("zh", saved.fixedTargetLanguage)

        val fakeCapture = FakeAudioCaptureEngine()
        val fakeSpeech = FakeSpeechEngine(
            scripted = ArrayDeque(
                listOf(
                    RecognitionOutcome.Success("নমস্কার", "bn", 0.92f, false, 0L, 900L),
                    RecognitionOutcome.Success("नमस्ते", "hi", 0.89f, false, 1000L, 1900L),
                    RecognitionOutcome.Success("Hello", "en", 0.95f, false, 2000L, 2800L)
                )
            )
        )
        val fakeTranslator = FakeOfflineTranslator()
        val imeBridge = ImeTextBridge(app)

        val coordinator = VoicePipelineCoordinator(
            audioCaptureEngine = fakeCapture,
            speechEngine = fakeSpeech,
            translationEngine = fakeTranslator,
            settingsRepository = settingsRepo,
            imeTextBridge = imeBridge,
            database = db
        )

        coordinator.startVoiceTyping(insertIntoIme = false)
        delay(50)
        fakeCapture.emit(FloatArray(1600), 0L, 900L)
        fakeCapture.emit(FloatArray(1600), 1000L, 1900L)
        fakeCapture.emit(FloatArray(1600), 2000L, 2800L)
        delay(150)

        val segments = coordinator.state.value.segments
        assertEquals(3, segments.size)
        assertEquals(listOf("bn", "hi", "en"), segments.map { it.detectedLanguageCode })
        assertEquals(listOf("zh", "zh", "zh"), segments.map { it.targetLanguageCode })
        assertEquals(listOf("你好(bn->zh)", "你好(hi->zh)", "你好(en->zh)"), segments.map { it.translatedText })
    }

    @Test
    fun `overlay PREVIEW_COPY mode publishes copy preview without committing into IME so user keeps Gboard`() = runBlocking {
        val settingsRepo = SettingsRepository(app)
        settingsRepo.setInputLanguages(listOf("bn", "en"))
        settingsRepo.setFixedTargetLanguage("zh")
        settingsRepo.setEnableTranslation(true)
        settingsRepo.setFloatingMicMode(FloatingMicMode.PREVIEW_COPY)

        val fakeCapture = FakeAudioCaptureEngine()
        val fakeSpeech = FakeSpeechEngine(
            scripted = ArrayDeque(
                listOf(RecognitionOutcome.Success("কেমন আছেন", "bn", 0.94f, false, 0L, 1100L))
            )
        )
        val fakeTranslator = FakeOfflineTranslator()
        val imeBridge = ImeTextBridge(app)
        val fakeIc = RecordingInputConnection()
        imeBridge.onEditorStarted(fakeIc, EditorInfo().apply {
            packageName = "com.whatsapp"
            inputType = InputType.TYPE_CLASS_TEXT
        })

        val coordinator = VoicePipelineCoordinator(
            audioCaptureEngine = fakeCapture,
            speechEngine = fakeSpeech,
            translationEngine = fakeTranslator,
            settingsRepository = settingsRepo,
            imeTextBridge = imeBridge,
            database = db
        )

        coordinator.startVoiceTyping(insertIntoIme = false, fromOverlay = true)
        delay(50)
        fakeCapture.emit(FloatArray(1600), 0L, 1100L)
        delay(150)

        assertEquals("", fakeIc.committedText)
        assertEquals("你好(bn->zh)", imeBridge.state.value.previewFallbackText)
        assertEquals(0, fakeIc.editorActionCalls)
    }

    @Test
    fun `ime bridge inserts at active cursor without auto-send and falls back to preview when no editor`() {
        val bridge = ImeTextBridge(app)

        // 1. No active editor -> PreviewOnly
        val fallback = bridge.insertFinalText("你好世界")
        assertTrue(fallback is InsertOutcome.PreviewOnly)
        assertEquals("你好世界", bridge.state.value.previewFallbackText)

        // 2. Active editor -> commits at cursor and never calls performEditorAction
        val fakeIc = RecordingInputConnection()
        val info = EditorInfo().apply {
            packageName = "com.whatsapp"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        bridge.onEditorStarted(fakeIc, info)
        val inserted = bridge.insertFinalText("你好世界")
        assertTrue(inserted is InsertOutcome.InsertedAtCursor)
        assertEquals("你好世界 ", fakeIc.committedText)
        assertEquals(0, fakeIc.editorActionCalls)
    }

    @Test
    fun `permission inspection reports missing mic and overlay and blocks capture cleanly`() {
        val perms = PermissionCenter.inspect(app)
        assertFalse(perms.microphoneGranted)
        assertFalse(perms.overlayGranted)
        assertFalse(perms.readyForFloatingVoiceTyping)
    }

    @Test
    fun `language route selector searchable dialogs allow picking beyond 10 inputs and ML Kit targets`() {
        var appliedInputs: List<String> = emptyList()
        var chosenTarget = ""
        var downloadTriggered = ""

        val mlStates = SupportedLanguages.all.associate { spec ->
            spec.code to TranslationModelInfo(
                languageCode = spec.code,
                displayName = spec.displayName,
                nativeName = spec.nativeName,
                isDownloaded = spec.code == "en"
            )
        }

        composeRule.setContent {
            VoxBridgeTheme {
                LanguageRouteSelector(
                    selectedInputs = listOf("en", "hi"),
                    fixedTarget = "en",
                    translationEnabled = true,
                    availableInputLanguages = SupportedLanguages.all,
                    installedInputCodes = setOf("en"),
                    availableTargetLanguages = SupportedLanguages.all,
                    mlKitStates = mlStates,
                    onSetInputLanguages = { appliedInputs = it },
                    onSelectTarget = { chosenTarget = it },
                    onDownloadTargetModel = { downloadTriggered = it }
                )
            }
        }

        composeRule.onNodeWithTag("open_input_lang_dialog_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("input_lang_search_field").performTextInput("Bengali")
        composeRule.onNodeWithTag("input_lang_row_bn").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("input_lang_done_btn").performClick()
        composeRule.waitForIdle()

        assertTrue("Expected bn in applied inputs: $appliedInputs", "bn" in appliedInputs)

        composeRule.onNodeWithTag("open_target_lang_dialog_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("target_lang_search_field").performTextInput("Chinese")
        composeRule.onNodeWithTag("target_lang_download_zh").assertIsDisplayed().performClick()
        assertEquals("zh", downloadTriggered)
        composeRule.onNodeWithTag("target_lang_row_zh").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("zh", chosenTarget)
    }
}

private class FakeAudioCaptureEngine : AudioCaptureEngine {
    private val _isCapturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()
    private val _audioLevel = MutableStateFlow(AudioLevelFrame())
    override val audioLevel: StateFlow<AudioLevelFrame> = _audioLevel.asStateFlow()
    private val _utterances = MutableSharedFlow<CapturedUtterance>(extraBufferCapacity = 16)
    override val utterances: SharedFlow<CapturedUtterance> = _utterances.asSharedFlow()

    override fun startCapture(scope: CoroutineScope, vadSilenceMs: Long): Result<Unit> {
        _isCapturing.value = true
        return Result.success(Unit)
    }

    override fun stopCapture() {
        _isCapturing.value = false
    }

    suspend fun emit(pcm: FloatArray, startMs: Long, endMs: Long) {
        _utterances.emit(CapturedUtterance(pcm, startMs, endMs))
    }
}

private class FakeSpeechEngine(
    private val scripted: ArrayDeque<RecognitionOutcome>
) : SpeechRecognitionEngine {
    override val engineId: String = "fake_tinyasr"
    override val displayName: String = "Fake TinyASR"
    private val _state = MutableStateFlow<EngineRuntimeState>(EngineRuntimeState.Ready)
    override val runtimeState: StateFlow<EngineRuntimeState> = _state.asStateFlow()

    override suspend fun refreshStatus(requiredInputLanguages: List<String>) {}
    override suspend fun detectLanguage(pcm16k: FloatArray, candidateLanguages: List<String>): LanguageDetectionResult? = null
    override suspend fun transcribeUtterance(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        forcedLanguageCode: String?,
        startMs: Long,
        endMs: Long,
        profile: PerformanceProfile
    ): RecognitionOutcome = scripted.removeFirst()

    override suspend fun transcribeFile(
        pcm16k: FloatArray,
        candidateLanguages: List<String>,
        profile: PerformanceProfile,
        onProgress: (Float) -> Unit
    ): Result<List<TranscriptSegment>> = Result.success(emptyList())

    override fun release() {}
}

private class FakeOfflineTranslator : TranslationEngine {
    override val engineId: String = "fake_mlkit"
    override val displayName: String = "Fake ML Kit"
    override val supportedLanguageCodes: List<String> = SupportedLanguages.all.map { it.code }
    override val modelStates: StateFlow<Map<String, TranslationModelInfo>> =
        MutableStateFlow(emptyMap())

    override suspend fun refreshDownloadedModels() {}
    override suspend fun isModelDownloaded(languageCode: String): Boolean = true
    override suspend fun downloadModel(languageCode: String, requireWifi: Boolean): Result<Unit> = Result.success(Unit)
    override suspend fun deleteModel(languageCode: String): Result<Unit> = Result.success(Unit)
    override suspend fun translate(text: String, sourceLanguageCode: String, targetLanguageCode: String): Result<String> =
        Result.success("你好($sourceLanguageCode->$targetLanguageCode)")
}

private class RecordingInputConnection : InputConnection {
    var committedText: String = ""
    var editorActionCalls: Int = 0

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence = committedText
    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence = ""
    override fun getSelectedText(flags: Int): CharSequence? = null
    override fun getCursorCapsMode(reqModes: Int): Int = 0
    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null
    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean = true
    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean = true
    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean = true
    override fun setComposingRegion(start: Int, end: Int): Boolean = true
    override fun finishComposingText(): Boolean = true
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        committedText += text?.toString().orEmpty()
        return true
    }
    override fun commitCompletion(text: CompletionInfo?): Boolean = true
    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = true
    override fun setSelection(start: Int, end: Int): Boolean = true
    override fun performEditorAction(editorAction: Int): Boolean {
        editorActionCalls++
        return true
    }
    override fun performContextMenuAction(id: Int): Boolean = false
    override fun beginBatchEdit(): Boolean = true
    override fun endBatchEdit(): Boolean = true
    override fun sendKeyEvent(event: KeyEvent?): Boolean = true
    override fun clearMetaKeyStates(states: Int): Boolean = true
    override fun reportFullscreenMode(enabled: Boolean): Boolean = false
    override fun performPrivateCommand(action: String?, data: Bundle?): Boolean = false
    override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean = false
    override fun getHandler(): Handler? = null
    override fun closeConnection() {}
    override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean = false
}
