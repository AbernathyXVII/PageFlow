package com.gabriele.notionlocal.ui.screen

import androidx.compose.runtime.Composable
import java.io.InputStream

/** **Il file da importare** (dal 01/12/2026): scelto, [onPicked] col suo nome e il modo di leggerlo. */
@Composable
expect fun rememberImportPicker(title: String, extensions: Set<String>, onPicked: (label: String, open: () -> InputStream) -> Unit): () -> Unit
