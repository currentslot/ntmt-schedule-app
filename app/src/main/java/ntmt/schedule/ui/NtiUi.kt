package ntmt.schedule.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import ntmt.schedule.data.Nti
import ntmt.schedule.data.NtmtApi
import java.io.File
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SchoolSelector(nti: Boolean, change: (Boolean) -> Unit) {
    var files by remember { mutableStateOf(false) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("НТИ", "НТМТ").forEachIndexed { index, name ->
            SegmentedButton(
                selected = nti == (index == 0),
                onClick = { change(index == 0) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
            ) { Text(name) }
        }
    }
    if (nti) {
        TextButton(onClick = { files = true }, modifier = Modifier.fillMaxWidth()) { Text("Расписание в файлах") }
    }
    if (files) NtiFiles { files = false }
}

private const val SITE = "https://nti.urfu.ru/schedule"

internal fun ntiCachedFile(folder: File, url: String): File {
    val key = java.util.UUID.nameUUIDFromBytes(url.toByteArray())
    return File(folder, "$key.${url.substringAfterLast('.').lowercase()}")
}

@Composable
private fun NtiFiles(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var documents by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var downloaded by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    val folder = File(context.cacheDir, "share/nti")
    LaunchedEffect(Unit) {
        try {
            val result = withContext(Dispatchers.IO) {
                val index = File(folder, "list.txt")
                val fresh = runCatching { Nti.documents(NtmtApi.get(SITE)) }.getOrNull()
                if (!fresh.isNullOrEmpty()) {
                    folder.mkdirs()
                    index.writeText(fresh.joinToString("\n") { it.second + "\t" + it.first.replace('\n', ' ') })
                    fresh to false
                } else {
                    val saved = if (index.exists()) index.readLines().map { it.substringAfter('\t') to it.substringBefore('\t') } else emptyList()
                    saved to true
                }
            }
            downloaded = withContext(Dispatchers.IO) {
                result.first.map { it.second }.filter { ntiCachedFile(folder, it).length() > 0 }.toSet()
            }
            documents = result.first
            if (result.second) message = if (documents.isEmpty()) "Список недоступен. Проверьте раздел на сайте НТИ." else "Сохранённый список. Проверьте актуальность на сайте."
        } catch (_: Exception) {
            message = "Не удалось загрузить список."
        } finally { busy = false }
    }
    AlertDialog(
        onDismissRequest = close,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Файлы НТИ", Modifier.weight(1f))
                Box(Modifier.size(24.dp)) {
                    if (busy) CircularProgressIndicator(
                        modifier = Modifier.fillMaxSize().semantics { contentDescription = "Загрузка" },
                        strokeWidth = 2.dp,
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                message?.let { item { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                items(documents, key = { it.second }) { (title, url) ->
                    val ext = url.substringAfterLast('.').lowercase()
                    OutlinedCard(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val (file, cached) = withContext(Dispatchers.IO) {
                                    folder.mkdirs()
                                    val target = ntiCachedFile(folder, url)
                                    val tmp = File.createTempFile("nti", ".part", folder)
                                    try {
                                        val conn = URL(url).openConnection().apply {
                                            connectTimeout = 10000
                                            readTimeout = 20000
                                            setRequestProperty("User-Agent", NtmtApi.USER_AGENT)
                                        }
                                        conn.getInputStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                                        check(tmp.length() > 0 && tmp.renameTo(target))
                                        target to false
                                    } catch (e: Exception) {
                                        if (target.length() <= 0) throw e
                                        target to true
                                    } finally { tmp.delete() }
                                }
                                downloaded = downloaded + url
                                message = if (cached) "Открыта сохранённая копия." else null
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime ?: "application/octet-stream")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            } catch (e: CancellationException) { throw e }
                            catch (_: android.content.ActivityNotFoundException) { message = "Нет приложения для $ext. Файл можно скачать с сайта НТИ." }
                            catch (_: Exception) { message = "Не удалось открыть документ. Проверьте подключение." }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.fillMaxWidth().snowCap(depth = 5.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(ext.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.weight(1f))
                                if (url in downloaded) {
                                    Text("✓ Загружен", style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                }
                            }
                            Text(title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE))) }
                .onFailure { message = "Браузер недоступен" }
        }) { Text("Сайт НТИ") } },
        confirmButton = { TextButton(onClick = close) { Text("Закрыть") } },
    )
}
