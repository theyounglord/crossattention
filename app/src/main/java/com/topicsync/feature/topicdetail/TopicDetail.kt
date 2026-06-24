package com.topicsync.feature.topicdetail

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.topicsync.core.crdt.Order
import com.topicsync.core.model.*
import com.topicsync.di.ServiceLocator
import com.topicsync.sync.SyncStatus
import com.topicsync.ui.components.*
import com.topicsync.ui.theme.Decided
import com.topicsync.ui.theme.Muted
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class TopicDetailViewModel(val topicId: String) : ViewModel() {
    private val repo = ServiceLocator.topics
    val sync = ServiceLocator.sync

    val state = repo.observeTopic(topicId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TopicState.empty(topicId))
    val me = ServiceLocator.profiles.profile.map { it?.userId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val status = sync.status

    var activity by mutableStateOf<List<ActivityEvent>>(emptyList()); private set
    var code by mutableStateOf(""); private set

    init { viewModelScope.launch { repo.touchOpened(topicId); code = repo.codeFor(topicId) ?: "" } }

    fun connectTo(address: String) = viewModelScope.launch {
        repo.codeFor(topicId)?.let { sync.connectTo(address, topicId, it) }
    }

    fun fileFor(hash: String): File = ServiceLocator.blobs.fileFor(hash)
    fun setHeading(h: String, s: String) = viewModelScope.launch { repo.setHeading(topicId, h, s) }
    fun addTag(t: String) = viewModelScope.launch { repo.addTag(topicId, t) }
    fun removeTag(t: String) = viewModelScope.launch { repo.removeTag(topicId, t) }
    fun addCategory(title: String, after: Double?) = viewModelScope.launch { repo.addCategory(topicId, title, Order.between(after, null)) }
    fun deleteCategory(id: String) = viewModelScope.launch { repo.deleteCategory(topicId, id) }
    fun renameCategory(id: String, title: String) = viewModelScope.launch { repo.setCategory(topicId, id, "title", title) }
    fun moveCategory(id: String, order: Double) = viewModelScope.launch { repo.moveCategory(topicId, id, order) }
    fun addQuestion(categoryId: String, text: String, priority: String, tag: String, hint: String, after: Double?) =
        viewModelScope.launch { repo.addQuestion(topicId, categoryId, text, priority, tag, hint, Order.between(after, null)) }
    fun toggleCheer(q: Question) = viewModelScope.launch {
        val on = me.value !in q.cheers; repo.cheer(topicId, q.id, on)
    }
    fun attach(parentId: String, uri: android.net.Uri) = viewModelScope.launch { repo.addAttachment(topicId, parentId, uri) }
    fun loadActivity() = viewModelScope.launch { activity = repo.activity(topicId) }

    fun exportMarkdown(): String = buildString {
        val s = state.value
        appendLine("# ${s.heading}"); if (s.sub.isNotBlank()) appendLine("_${s.sub}_")
        if (s.tags.isNotEmpty()) appendLine(s.tags.joinToString(" ") { "`$it`" })
        appendLine()
        s.categories.forEach { c ->
            appendLine("## ${c.title}")
            if (c.info.isNotBlank()) appendLine(c.info)
            c.questions.forEach { q ->
                appendLine("- [${if (q.answered) "x" else " "}] **${q.text}** _(${q.priority}, ♥${q.cheerCount})_")
                q.answers.forEach { a -> appendLine("    - ${a.authorName}: ${a.text}") }
            }
            appendLine()
        }
    }
}

@Composable
private fun detailVM(topicId: String): TopicDetailViewModel =
    viewModel(key = topicId, factory = viewModelFactory { initializer { TopicDetailViewModel(topicId) } })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicDetailScreen(topicId: String, onBack: () -> Unit, onOpenQuestion: (String) -> Unit) {
    val vm = detailVM(topicId)
    val state by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var query by remember { mutableStateOf("") }
    var editHeader by remember { mutableStateOf(false) }
    var addTag by remember { mutableStateOf(false) }
    var addCat by remember { mutableStateOf(false) }
    var addQForCat by remember { mutableStateOf<Category?>(null) }
    var showActivity by remember { mutableStateOf(false) }
    var showConnect by remember { mutableStateOf(false) }

    val topicAttachPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.attach(topicId, it) }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(state.heading.ifBlank { "Topic" }, maxLines = 1) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { vm.loadActivity(); showActivity = true }) { Icon(Icons.Default.History, "Activity") }
                IconButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, vm.exportMarkdown()) }
                    context.startActivity(Intent.createChooser(send, "Export topic"))
                }) { Icon(Icons.Default.Share, "Export") }
                IconButton(onClick = { editHeader = true }) { Icon(Icons.Default.Edit, "Edit") }
            }
        )
    }) { pad ->
        val cats = remember(state, query) {
            if (query.isBlank()) state.categories
            else state.categories.map { c -> c.copy(questions = c.questions.filter { it.text.contains(query, true) }) }
                .filter { it.questions.isNotEmpty() || it.title.contains(query, true) }
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            item {
                AppCard {
                    if (state.sub.isNotBlank()) Text(state.sub, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    StatusLine(status)
                    Spacer(Modifier.height(10.dp))
                    ProgressMeter(state.answered, state.total)
                    Spacer(Modifier.height(10.dp))
                    FlowTags(state.tags, onAdd = { addTag = true }, onRemove = { vm.removeTag(it) })
                }
            }

            item { SyncPanel(status = status, code = vm.code, onConnect = { showConnect = true }) }

            item {
                OutlinedTextField(query, { query = it }, label = { Text("Search questions") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }

            if (state.attachments.isNotEmpty()) item {
                AttachmentStrip("Topic files", state.attachments, vm::fileFor)
            }

            items(cats, key = { it.id }) { c ->
                val idx = state.categories.indexOfFirst { it.id == c.id }
                CategorySection(
                    category = c, index = idx, total = state.categories.size, me = me,
                    fileFor = vm::fileFor,
                    onMoveUp = {
                        val list = state.categories
                        val newOrder = Order.between(list.getOrNull(idx - 2)?.order, list[idx - 1].order)
                        vm.moveCategory(c.id, newOrder)
                    },
                    onMoveDown = {
                        val list = state.categories
                        val newOrder = Order.between(list[idx + 1].order, list.getOrNull(idx + 2)?.order)
                        vm.moveCategory(c.id, newOrder)
                    },
                    onDelete = { vm.deleteCategory(c.id) },
                    onAddQuestion = { addQForCat = c },
                    onCheer = { vm.toggleCheer(it) },
                    onOpenQuestion = onOpenQuestion
                )
            }

            item {
                OutlinedButton(onClick = { addCat = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add folder")
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { topicAttachPicker.launch("*/*") }) {
                    Icon(Icons.Default.AttachFile, null); Spacer(Modifier.width(6.dp)); Text("Attach file to topic")
                }
            }
        }
    }

    if (editHeader) EditHeaderDialog(state.heading, state.sub, { editHeader = false }) { h, s -> editHeader = false; vm.setHeading(h, s) }
    if (addTag) TextEntryDialog("Add tag", "Tag", { addTag = false }) { addTag = false; vm.addTag(it) }
    if (addCat) TextEntryDialog("Add folder", "Folder name", { addCat = false }) { addCat = false; vm.addCategory(it, state.categories.lastOrNull()?.order) }
    addQForCat?.let { cat ->
        AddQuestionDialog({ addQForCat = null }) { text, pr, tag, hint ->
            addQForCat = null; vm.addQuestion(cat.id, text, pr, tag, hint, cat.questions.lastOrNull()?.order)
        }
    }
    if (showActivity) ActivityDialog(vm.activity) { showActivity = false }
    if (showConnect) TextEntryDialog("Connect to a device", "Host address e.g. 192.168.1.5", { showConnect = false }) { showConnect = false; vm.connectTo(it) }
}

@Composable
private fun StatusLine(status: SyncStatus) {
    val txt = when {
        status.peers > 0 -> "● live · ${status.peers} connected"
        status.advertising -> "● sharing · waiting for a peer"
        else -> "○ local only"
    }
    val color = if (status.peers > 0) Decided else Muted
    Text(txt, style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
private fun SyncPanel(status: SyncStatus, code: String, onConnect: () -> Unit) {
    AppCard {
        Eyebrow("Live sync")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MonoLabel("CODE  $code", MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                MonoLabel("THIS DEVICE  ${status.address ?: "starting…"}")
            }
            Column(horizontalAlignment = Alignment.End) {
                MonoLabel("connected ${status.peers}", if (status.peers > 0) Decided else Muted)
                MonoLabel("seen ${status.discovered}")
            }
        }
        status.note?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        Text("Others join with the code above. If it doesn't connect on its own, share THIS DEVICE address and have them enter it, or tap Connect to reach a host directly.",
            style = MaterialTheme.typography.bodyMedium, color = Muted)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onConnect) {
            Icon(Icons.Default.Wifi, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Connect to a device")
        }
    }
}

@Composable
private fun FlowTags(tags: List<String>, onAdd: () -> Unit, onRemove: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.take(6).forEach { t ->
                AssistChip(onClick = { onRemove(t) }, label = { Text(t) },
                    trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) })
            }
        }
        TextButton(onClick = onAdd) { Text("+ tag") }
    }
}

@Composable
private fun CategorySection(
    category: Category, index: Int, total: Int, me: String?,
    fileFor: (String) -> File,
    onMoveUp: () -> Unit, onMoveDown: () -> Unit, onDelete: () -> Unit,
    onAddQuestion: () -> Unit, onCheer: (Question) -> Unit, onOpenQuestion: (String) -> Unit
) {
    SectionCard(accent = accentFor(category.id)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(category.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                MonoLabel("${category.questions.count { it.answered }}/${category.questions.size} decided")
            }
            IconButton(onClick = onMoveUp, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, "Up") }
            IconButton(onClick = onMoveDown, enabled = index < total - 1) { Icon(Icons.Default.KeyboardArrowDown, "Down") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Delete") }
        }
        if (category.info.isNotBlank()) Text(category.info, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        category.questions.forEach { q ->
            QuestionRow(q, me, onCheer = { onCheer(q) }) { onOpenQuestion(q.id) }
            Spacer(Modifier.height(6.dp))
        }
        if (category.attachments.isNotEmpty()) AttachmentStrip("Folder files", category.attachments, fileFor)
        TextButton(onClick = onAddQuestion) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Add question") }
    }
}

@Composable
private fun QuestionRow(q: Question, me: String?, onCheer: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(q.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PriorityPill(q.priority); TagPill(q.tag)
                if (q.answered) Pill("decided", Decided, Color(0xFFEAFAF1))
                if (q.attachments.isNotEmpty()) Icon(Icons.Default.AttachFile, null, Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val cheered = me != null && me in q.cheers
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onCheer) {
                Icon(if (cheered) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Cheer",
                    tint = if (cheered) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("${q.cheerCount}", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun AttachmentStrip(label: String, attachments: List<Attachment>, fileFor: (String) -> File) {
    Column(Modifier.padding(vertical = 6.dp)) {
        MonoLabel(label.uppercase())
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            attachments.take(6).forEach { a ->
                if (a.isImage && fileFor(a.hash).exists()) {
                    AsyncImage(model = fileFor(a.hash), contentDescription = a.filename,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)))
                } else {
                    Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (fileFor(a.hash).exists()) Icons.Default.InsertDriveFile else Icons.Default.CloudDownload,
                            null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(a.filename, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditHeaderDialog(heading: String, sub: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var h by remember { mutableStateOf(heading) }; var s by remember { mutableStateOf(sub) }
    AlertDialog(onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onSave(h, s) }, enabled = h.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Edit topic") },
        text = {
            Column {
                OutlinedTextField(h, { h = it }, label = { Text("Heading") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(s, { s = it }, label = { Text("Subheading") }, modifier = Modifier.fillMaxWidth())
            }
        })
}

@Composable
fun TextEntryDialog(title: String, label: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var v by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(v) }, enabled = v.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) })
}

@Composable
private fun AddQuestionDialog(onDismiss: () -> Unit, onConfirm: (String, String, String, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("med") }
    var tag by remember { mutableStateOf("new") }
    AlertDialog(onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(text, priority, tag, hint) }, enabled = text.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("New question") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text("Question") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(hint, { hint = it }, label = { Text("Hint (optional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("Priority", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("crit", "high", "med").forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Tag", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("new", "asked", "blocker").forEach { t ->
                        FilterChip(selected = tag == t, onClick = { tag = t }, label = { Text(t) })
                    }
                }
            }
        })
}

@Composable
private fun ActivityDialog(events: List<ActivityEvent>, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Activity") },
        text = {
            if (events.isEmpty()) Text("No activity yet.")
            else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(events) { e -> Text("• ${e.action}", style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 3.dp)) }
            }
        })
}
