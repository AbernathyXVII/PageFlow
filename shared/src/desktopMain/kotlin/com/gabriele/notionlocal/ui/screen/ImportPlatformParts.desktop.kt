package com.gabriele.notionlocal.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.gabriele.notionlocal.platform.SystemFileDialog
import kotlinx.coroutines.launch
import java.io.InputStream

@Composable
actual fun rememberImportPicker(title: String, extensions: Set<String>, onPicked: (label: String, open: () -> InputStream) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    return {
        scope.launch {
            val chosen = SystemFileDialog.open(title, extensions) ?: return@launch
            picked(chosen.name) { chosen.inputStream() }
        }
    }
}
