package com.example.engine.tinyasr

object TinyAsrNativeBridge {
    const val TARGET_PROTOCOL_VERSION = 10

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("tinyasr_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun libraryVersion(): Int =
        if (isNativeLoaded) {
            runCatching { nativeGetVersion() }.getOrDefault(TARGET_PROTOCOL_VERSION)
        } else {
            TARGET_PROTOCOL_VERSION
        }

    external fun nativeGetVersion(): Int

    external fun nativeLoadModels(
        asrPath: String,
        vadPath: String,
        parPath: String?
    ): Long

    external fun nativeFreeModels(handle: Long)

    external fun nativeLoadLid(lidPath: String): Long

    external fun nativeFreeLid(handle: Long)

    external fun nativeDetectLanguage(
        lidHandle: Long,
        pcm: FloatArray,
        candidatesCsv: String
    ): String?

    external fun nativeCreateSession(
        modelHandle: Long,
        lang: String,
        threads: Int
    ): Long

    external fun nativePushSessionPcm(
        sessionHandle: Long,
        pcm: FloatArray
    ): String?

    external fun nativeFinishSession(sessionHandle: Long): String?

    external fun nativeFreeSession(sessionHandle: Long)

    external fun nativeCreateFileSession(
        modelHandle: Long,
        lang: String,
        threads: Int
    ): Long

    external fun nativePushFilePcm(
        fileHandle: Long,
        pcm: FloatArray
    ): Int

    external fun nativeNextFileSegment(fileHandle: Long): String?

    external fun nativeFinishFileSession(fileHandle: Long): String?

    external fun nativeFreeFileSession(fileHandle: Long)
}
