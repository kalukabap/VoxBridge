package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun NativeGuideScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("native_guide_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("ARM64 TinyASR Native Setup", style = MaterialTheme.typography.headlineSmall)
            }
        }

        item {
            GuideStepCard(
                title = "1. Zero-PC Option: GitHub Actions CI Build",
                body = "AI Studio builds Android APKs without NDK/Rust. VoxBridge includes .github/workflows/build-tinyasr-apk.yml so you never need a PC or terminal:\n\n1) Push/sync this repo to GitHub.\n2) Open Actions → 'Build TinyASR ARM64 APK' → Run workflow.\n3) Download the 'VoxBridge-TinyASR-ARM64-debug' APK artifact containing lib/arm64-v8a/libtinyasr_jni.so."
            )
        }

        item {
            GuideStepCard(
                title = "2. Workstation Option: Compile TinyASR (arm64-v8a)",
                body = "If building locally with Rust + Android NDK r26+:\n\nchmod +x native/build_tinyasr_android.sh\n./native/build_tinyasr_android.sh\n\nCompiles dkaraush/tinyasr with --features c-api for ARM64 NEON INT4 and copies tinyasr.h / tinylid.h."
            )
        }

        item {
            GuideStepCard(
                title = "3. Assemble APK with Native JNI Bridge",
                body = "./gradlew :app:assembleDebug -PenableNativeTinyAsr=true\n\napp/build.gradle.kts automatically enables CMake 3.22.1 (16KB page aligned) and packages libtinyasr_jni.so for arm64-v8a."
            )
        }

        item {
            GuideStepCard(
                title = "4. Import .tzf.gz & Helper Models Offline",
                body = "Open Model Manager → tap 'Auto-Setup Helpers & Selected' or 'Import .tzf.gz' to install en.tzf.gz, hi-mr-ur.tzf.gz, bn.tzf.gz, ja.tzf.gz, zh.tzf.gz, silero_vad.onnx, tinylid.bin, and tinypar.tpar."
            )
        }
    }
}

@Composable
private fun GuideStepCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}
