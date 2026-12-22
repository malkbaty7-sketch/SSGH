package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.showAppNotice

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.data.StoryBookEntity
import com.forgeprom.studio.ui.components.EmptyState
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.i18n.Text as LocalizedText
import com.forgeprom.studio.ui.state.StoryBooksViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Durable local story-book library. Extraction never leaves the device; the
 * gateway index remains a separate, explicit action in the scene dialog.
 */
@Composable
fun StoryBooksScreen(container: AppContainer, viewModel: StoryBooksViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingPdf by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<StoryBookEntity?>(null) }
    var deleting by remember { mutableStateOf<StoryBookEntity?>(null) }
    var bibleBook by remember { mutableStateOf<StoryBookEntity?>(null) }

    LaunchedEffect(state.message, state.error) {
        if (state.message != null || state.error != null) {
            // Messages are surfaced in-place; keep them until the next action.
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingUri = uri; pendingPdf = true; title = "" }
    }
    val epubPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { pendingUri = uri; pendingPdf = false; title = "" }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeading("مكتبة الكتب المحلية", icon = Icons.Outlined.MenuBook)
        LocalizedText(
            "تُحفظ الكتب المستخرجة على هذا الجهاز. لا يُرسل النص إلى البوابة أو أي مزوّد إلا عند فهرسة صريحة من نافذة المشهد.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !state.busy, onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) {
                LocalizedText("استيراد PDF")
            }
            OutlinedButton(
                enabled = !state.busy,
                onClick = { epubPicker.launch(arrayOf("application/epub+zip", "application/octet-stream")) }
            ) { LocalizedText("استيراد EPUB") }
        }
        if (state.busy) ScreenNotice("جارٍ استخراج الكتاب وحفظه محلياً…", loading = true)
        state.error?.let { ScreenNotice(it) }
        state.message?.let { ScreenNotice(it) }

        if (state.loading) ScreenNotice("جارٍ تحميل المكتبة…", loading = true)
        else if (state.books.isEmpty()) EmptyState(
            text = "لا توجد كتب محلية بعد. استورد PDF نصياً أو EPUB غير محمي.",
            icon = Icons.Outlined.MenuBook
        ) else LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) { items(state.books, key = { it.id }) { book ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalizedText(book.title, style = MaterialTheme.typography.titleMedium)
                    LocalizedText(
                        "${book.sourceType.uppercase()} · ${book.partCount} جزءاً · ${formatDate(book.updatedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (book.sourceName.isNotBlank()) LocalizedText(
                        book.sourceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.openBook(book) }) { LocalizedText("فتح") }
                        OutlinedButton(onClick = { bibleBook = book }) { LocalizedText("مرجع القصة") }
                        OutlinedButton(onClick = { renaming = book }) { LocalizedText("تسمية") }
                        OutlinedButton(onClick = { deleting = book }) { LocalizedText("حذف") }
                    }
                }
            }
        } }
    }

    bibleBook?.let { book ->
        val loaded = remember(book.id) { container.storyBibles.load(book.id) }
        var charsText by remember(book.id) {
            mutableStateOf(loaded.characters.joinToString("\n") { "${it.name} | ${it.role} | ${it.traits}" })
        }
        var locsText by remember(book.id) {
            mutableStateOf(loaded.locations.joinToString("\n") { "${it.name} | ${it.description}" })
        }
        var timelineText by remember(book.id) {
            mutableStateOf(loaded.timeline.sortedBy { it.order }.joinToString("\n") { it.summary })
        }
        var rulesText by remember(book.id) { mutableStateOf(loaded.rules) }
        AlertDialog(
            onDismissRequest = { bibleBook = null },
            title = { LocalizedText("مرجع القصة (Story Bible): ${book.title}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = charsText,
                        onValueChange = { charsText = it },
                        label = { LocalizedText("الشخصيات (الاسم | الدور | السمات)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = locsText,
                        onValueChange = { locsText = it },
                        label = { LocalizedText("الأماكن (المكان | الوصف)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timelineText,
                        onValueChange = { timelineText = it },
                        label = { LocalizedText("الخط الزمني (حدث في كل سطر)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rulesText,
                        onValueChange = { rulesText = it },
                        label = { LocalizedText("قواعد عالم القصة") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = {
                        val md = com.forgeprom.studio.domain.MarkdownExporter.exportStoryBibleMarkdown(
                            book.title,
                            container.storyBibles.load(book.id)
                        )
                        com.forgeprom.studio.core.util.Exporter.copyToClipboard(context, md)
                        context.showAppNotice("تم نسخ مرجع القصة بصيغة Markdown")
                    }) { LocalizedText("نسخ Markdown") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chars = charsText.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
                        val parts = line.split("|").map { it.trim() }
                        com.forgeprom.studio.core.story.StoryCharacter(
                            name = parts.getOrElse(0) { line },
                            role = parts.getOrElse(1) { "" },
                            traits = parts.getOrElse(2) { "" }
                        )
                    }
                    val locs = locsText.lines().map { it.trim() }.filter { it.isNotBlank() }.map { line ->
                        val parts = line.split("|").map { it.trim() }
                        com.forgeprom.studio.core.story.StoryLocation(
                            name = parts.getOrElse(0) { line },
                            description = parts.getOrElse(1) { "" }
                        )
                    }
                    val events = timelineText.lines().map { it.trim() }.filter { it.isNotBlank() }
                        .mapIndexed { idx, summary ->
                            com.forgeprom.studio.core.story.StoryTimelineEvent(order = idx + 1, summary = summary)
                        }
                    container.storyBibles.save(
                        com.forgeprom.studio.core.story.StoryBible(
                            scopeKey = book.id,
                            characters = chars,
                            locations = locs,
                            timeline = events,
                            rules = rulesText.trim()
                        )
                    )
                    bibleBook = null
                }) { LocalizedText("حفظ") }
            },
            dismissButton = { TextButton(onClick = { bibleBook = null }) { LocalizedText("إلغاء") } }
        )
    }

    pendingUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingUri = null },
            title = { LocalizedText("حفظ الكتاب في المكتبة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalizedText("يُستخرج النص على الجهاز ويُحفظ محلياً فقط. لا يدعم التطبيق ملفات PDF الممسوحة ضوئياً (OCR).")
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(200) },
                        label = { LocalizedText("عنوان الكتاب") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importBook(context, uri, pendingPdf, title)
                    pendingUri = null
                }) { LocalizedText("استيراد") }
            },
            dismissButton = { TextButton(onClick = { pendingUri = null }) { LocalizedText("إلغاء") } }
        )
    }

    renaming?.let { book ->
        var name by remember(book.id) { mutableStateOf(book.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { LocalizedText("تسمية الكتاب") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(200) },
                    label = { LocalizedText("العنوان") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    viewModel.rename(book.id, name)
                    renaming = null
                }) { LocalizedText("حفظ") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { LocalizedText("إلغاء") } }
        )
    }

    deleting?.let { book ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { LocalizedText("حذف الكتاب؟") },
            text = { LocalizedText("سيُحذف الكتاب وأجزاؤه المحلية. لا يؤثر ذلك على فهرس البوابة.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(book.id); deleting = null }) {
                    LocalizedText("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { LocalizedText("إلغاء") } }
        )
    }

    state.openBook?.let { book ->
        AlertDialog(
            onDismissRequest = viewModel::closeBook,
            title = { LocalizedText(book.title) },
            text = {
                if (state.openText.isBlank()) ScreenNotice("جارٍ فتح الأجزاء…", loading = true)
                else Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                ) { LocalizedText(state.openText) }
            },
            confirmButton = { TextButton(onClick = viewModel::closeBook) { LocalizedText("إغلاق") } }
        )
    }
}

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(timestamp))
