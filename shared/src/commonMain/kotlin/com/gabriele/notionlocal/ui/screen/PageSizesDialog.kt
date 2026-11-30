package com.gabriele.notionlocal.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gabriele.notionlocal.data.AppDatabase
import com.gabriele.notionlocal.data.PageImageStore
import com.gabriele.notionlocal.data.PageSize
import com.gabriele.notionlocal.data.measurePages
import com.gabriele.notionlocal.platform.LocalPlatformContext
import com.gabriele.notionlocal.ui.i18n.Strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * **"Page sizes"** (dal 30/11/2026, chiesto dall'utente in Settings): quanto occupa ogni pagina sul dispositivo,
 * dalla più pesante, in byte, KB, MB… (vedi `measurePages`). Le pagine nel cestino lo dicono accanto al nome.
 */
@Composable
fun PageSizesDialog(
    onDismiss: () -> Unit,
    /** Il conto (nei test, uno già fatto): di suo [measurePages] sul database dell'app. */
    measure: (suspend () -> List<PageSize>)? = null
) {
    val context = LocalPlatformContext.current
    var sizes by remember { mutableStateOf<List<PageSize>?>(null) }
    // Si conta fuori dal disegno: sono tutte le righe del database e i file sul disco.
    LaunchedEffect(Unit) {
        sizes = measure?.invoke() ?: withContext(Dispatchers.IO) { measurePages(AppDatabase.getInstance(context), PageImageStore(context)) }
    }
    FitAlertDialog(
        onDismissRequest = onDismiss,
        // Con la lista che scorre (`LazyColumn`) la finestra del PC non può chiedere quanto è larga (30/11/2026,
        // trovato dall'utente: "Asking for intrinsic measurements of SubcomposeLayout layouts is not supported").
        fitContent = false,
        title = { Text(Strings.pageSizes) },
        text = {
            val list = sizes
            if (list == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Column {
                    Text(Strings.pageSizesTotal(formatFileSize(list.sumOf { it.bytes }), list.size), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        Strings.pageSizesHow,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                        items(list, key = { it.page.id }) { size ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                PageIconView(
                                    emoji = size.page.icon,
                                    iconImage = size.page.iconImage,
                                    isDatabase = size.page.isDatabase,
                                    size = 18.dp,
                                    iconSymbol = size.page.iconSymbol
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = size.page.title.ifBlank { Strings.untitled } + if (size.page.trashedAt != null) " · ${Strings.trash}" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.size(12.dp))
                                Text(
                                    formatFileSize(size.bytes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Strings.done) } }
    )
}
