package com.gabriele.notionlocal.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.gabriele.notionlocal.platform.LocalPlatformContext
import java.io.FileNotFoundException
import java.io.InputStream

@Composable
actual fun rememberImportPicker(title: String, extensions: Set<String>, onPicked: (label: String, open: () -> InputStream) -> Unit): () -> Unit {
    val context = LocalPlatformContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onPicked(fileLabel(context, uri)) {
                context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
            }
        }
    }
    // Un .enex non ha un tipo che Android conosca: si sceglie fra tutti i file.
    return { launcher.launch(arrayOf("*/*")) }
}
