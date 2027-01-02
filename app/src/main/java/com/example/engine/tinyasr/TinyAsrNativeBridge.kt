package com.example.engine.tinyasr

import com.example.BuildConfig

object TinyAsrNativeBridge {
    @Volatile
    private var loadAttempted = false

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var loadErrorMessage: String = ""

    @Synchronized
    private fun ensureLoaded() {
        if (loadAttempted) return
        loadAttempted = true
        if (!BuildConfig.TINYASR_NATIVE_ENABLED) {
            nativeLoaded = false
            loadErrorMessage = "Native ARM64 TinyASR library not bundled in this build variant."
            return
        }
        try {
            System.loadLibrary("tinyasr_jni")
            nativeLoaded = true
            loadErrorMessage = ""
        } catch (t: Throwable) {
            nativeLoaded = false
            loadErrorMessage = t.message ?: t::class.java.simpleName
        }
    }

    fun isNativeAvailable(): Boolean {
        ensureLoaded()
        return nativeLoaded
    }

    fun loadFailureReason(): String {
        ensureLoaded()
        return loadErrorMessage
    }

    fun libraryVersion(): Int {
        if (!isNativeAvailable()) return 10
        return runCatching { nativeVersion() }.getOrDefault(10)
    }

    fun lastError(): String {
        if (!isNativeAvailable()) return loadErrorMessage
        return runCatching { nativeGetLastError() }.getOrDefault("")
    }

    fun loadModels(
        asrPath: String,
        vadPath: String,
        paraPath: String?,
        threads: Int = 0
    ): Long {
        if (!isNativeAvailable()) return 0L
        return nativeLoadModels(asrPath, vadPath, paraPath, threads)
    }

    fun freeModels(handle: Long) {
        if (handle != 0L && isNativeAvailable()) {
            nativeFreeModels(handle)
        }
    }

    fun modelLanguages(handle: Long): List<String> {
        if (handle == 0L || !isNativeAvailable()) return emptyList()
        return nativeModelLanguages(handle).filter { it.isNotBlank() }
    }

    fun sessionNew(handle: Long, lang: String, beam: Int = 4, lowCpu: Int = 0): Long {
        if (handle == 0L || !isNativeAvailable()) return 0L
        return nativeSessionNew(handle, lang, beam, lowCpu)
    }

    fun sessionPush(sessionHandle: Long, pcm: FloatArray): String {
        if (sessionHandle == 0L || !isNativeAvailable()) return "[]"
        return nativeSessionPush(sessionHandle, pcm)
    }

    fun sessionFinish(sessionHandle: Long): String {
        if (sessionHandle == 0L || !isNativeAvailable()) return "[]"
        return nativeSessionFinish(sessionHandle)
    }

    fun sessionFree(sessionHandle: Long) {
        if (sessionHandle != 0L && isNativeAvailable()) {
            nativeSessionFree(sessionHandle)
        }
    }

    fun fileNew(handle: Long, lang: String, beam: Int = 4): Long {
        if (handle == 0L || !isNativeAvailable()) return 0L
        return nativeFileNew(handle, lang, beam)
    }

    fun filePush(fileHandle: Long, pcm: FloatArray) {
        if (fileHandle != 0L && isNativeAvailable()) {
            nativeFilePush(fileHandle, pcm)
        }
    }

    fun fileFinish(fileHandle: Long) {
        if (fileHandle != 0L && isNativeAvailable()) {
            nativeFileFinish(fileHandle)
        }
    }

    fun fileNext(fileHandle: Long): String? {
        if (fileHandle == 0L || !isNativeAvailable()) return null
        return nativeFileNext(fileHandle)
    }

    fun fileFree(fileHandle: Long) {
        if (fileHandle != 0L && isNativeAvailable()) {
            nativeFileFree(fileHandle)
        }
    }

    fun loadLid(lidPath: String, vadPath: String?, threads: Int = 0): Long {
        if (!isNativeAvailable()) return 0L
        return nativeLoadLid(lidPath, vadPath, threads)
    }

    fun freeLid(lidHandle: Long) {
        if (lidHandle != 0L && isNativeAvailable()) {
            nativeFreeLid(lidHandle)
        }
    }

    fun detectLanguage(lidHandle: Long, pcm: FloatArray, candidatesCsv: String?): String {
        if (lidHandle == 0L || !isNativeAvailable()) return ""
        return nativeDetectLanguage(lidHandle, pcm, candidatesCsv)
    }

    private external fun nativeVersion(): Int
    private external fun nativeGetLastError(): String
    private external fun nativeLoadModels(asrPath: String, vadPath: String, paraPath: String?, threads: Int): Long
    private external fun nativeFreeModels(modelsHandle: Long)
    private external fun nativeModelLanguages(modelsHandle: Long): Array<String>
    private external fun nativeSessionNew(modelsHandle: Long, lang: String, beam: Int, lowCpu: Int): Long
    private external fun nativeSessionPush(sessionHandle: Long, pcm: FloatArray): String
    private external fun nativeSessionFinish(sessionHandle: Long): String
    private external fun nativeSessionFree(sessionHandle: Long)
    private external fun nativeFileNew(modelsHandle: Long, lang: String, beam: Int): Long
    private external fun nativeFilePush(fileHandle: Long, pcm: FloatArray)
    private external fun nativeFileFinish(fileHandle: Long)
    private external fun nativeFileNext(fileHandle: Long): String?
    private external fun nativeFileFree(fileHandle: Long)
    private external fun nativeLoadLid(lidPath: String, vadPath: String?, threads: Int): Long
    private external fun nativeFreeLid(lidHandle: Long)
    private external fun nativeDetectLanguage(lidHandle: Long, pcm: FloatArray, candidates: String?): String
}
