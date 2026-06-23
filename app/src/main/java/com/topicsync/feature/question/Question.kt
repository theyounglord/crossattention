package com.topicsync.feature.question

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.topicsync.core.model.Answer
import com.topicsync.core.model.Question
import com.topicsync.core.model.TopicState
import com.topicsync.di.ServiceLocator
import com.topicsync.feature.topicdetail.AttachmentStrip
import com.topicsync.ui.components.*
import com.topicsync.ui.theme.Decided
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class QuestionViewModel(val topicId: String, val questionId: String) : ViewModel() {
    private val repo = ServiceLocator.topics
    val state = repo.observeTopic(topicId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TopicState.empty(topicId))
    val me = ServiceLocator.profiles.profile.map { it?.userId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun question(s: TopicState): Question? =
        s.categories.firstNotNullOfOrNull { c -> c.questions.firstOrNull { it.id == questionId } }

    fun fileFor(hash: String): File = ServiceLocator.blobs.fileFor(hash)
    fun setText(text: String) = viewModelScope.launch { repo.setQuestion(topicId, questionId, "text", text) }
    fun setPriority(p: String) = viewModelScope.launch { repo.setQuestion(topicId, questionId, "priority", p) }
    fun setTag(t: String) = viewModelScope.launch { repo.setQuestion(topicId, questionId, "qtag", t) }
    fun toggleCheer(q: Question) = viewModelScope.launch { repo.cheer(topicId, questionId, me.value !in q.cheers) }
    fun addAnswer(text: String) = viewModelScope.launch { repo.addAnswer(topicId, questionId, text) }
    fun deleteAnswer(id: String) = viewModelScope.launch { repo.deleteAnswer(topicId, id) }
    fun accept(answerId: String?, current: String?) =
        viewModelScope.launch { repo.acceptAnswer(topicId, questionId, if (current == answerId) null else answerId) }
    fun attach(uri: android.net.Uri) = viewModelScope.launch { repo.addAttachment(topicId, questionId, uri) }
    fun deleteQuestion(onDone: () -> Unit) = viewModelScope.launch { repo.deleteQuestion(topicId, questionId); onDone() }
}

@Composable
private fun questionVM(topicId: String, questionId: String): QuestionViewModel =
    viewModel(key = "$topicId/$questionId",
        factory = viewModelFactory { initializer { QuestionViewModel(topicId, questionId) } })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionScreen(topicId: String, questionId: String, onBack: () -> Unit) {
    val vm = questionVM(topicId, questionId)
    val state by vm.state.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val q = vm.question(state)

    var editText by remember { mutableStateOf(false) }
    var answerText by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { vm.attach(it) } }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Question") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { editText = true }) { Icon(Icons.Default.Edit, "Edit") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.DeleteOutline, "Delete") }
            })
    }) { pad ->
        if (q == null) { CenterMessage("This question is no longer here."); return@Scaffold }
        val cheered = me != null && me in q.cheers

        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {

            item {
                AppCard {
                    Text(q.text, style = MaterialTheme.typography.titleLarge)
                    if (q.hint.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(q.hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { vm.toggleCheer(q) },
                            leadingIcon = { Icon(if (cheered) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
                                Modifier.size(16.dp), tint = if (cheered) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurfaceVariant) },
                            label = { Text("${q.cheerCount} cheer${if (q.cheerCount == 1) "" else "s"}") })
                        if (q.answered) Pill("decided", Decided, Color(0xFFEAFAF1))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Priority", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("crit", "high", "med").forEach { p ->
                            FilterChip(selected = q.priority == p, onClick = { vm.setPriority(p) }, label = { Text(p) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Tag", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("new", "asked", "blocker").forEach { t ->
                            FilterChip(selected = q.tag == t, onClick = { vm.setTag(t) }, label = { Text(t) })
                        }
                    }
                }
            }

            item { Text("Answers", style = MaterialTheme.typography.titleMedium) }

            if (q.answers.isEmpty()) item {
                Text("No answers yet. Add the first one below.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            items(q.answers, key = { it.id }) { a ->
                AnswerCard(a, accepted = q.acceptedAnswerId == a.id, isMine = a.authorUserId == me,
                    onAccept = { vm.accept(a.id, q.acceptedAnswerId) }, onDelete = { vm.deleteAnswer(a.id) })
            }

            item {
                AppCard {
                    OutlinedTextField(answerText, { answerText = it }, label = { Text("Write an answer") },
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.addAnswer(answerText.trim()); answerText = "" },
                        enabled = answerText.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("Post answer") }
                }
            }

            if (q.attachments.isNotEmpty()) item { AppCard { AttachmentStrip("Attachments", q.attachments, vm::fileFor) } }

            item {
                OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AttachFile, null); Spacer(Modifier.width(6.dp)); Text("Attach image or file")
                }
            }
        }
    }

    if (editText && q != null) {
        var t by remember { mutableStateOf(q.text) }
        AlertDialog(onDismissRequest = { editText = false },
            confirmButton = { TextButton(onClick = { vm.setText(t); editText = false }, enabled = t.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editText = false }) { Text("Cancel") } },
            title = { Text("Edit question") },
            text = { OutlinedTextField(t, { t = it }, modifier = Modifier.fillMaxWidth()) })
    }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteQuestion(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            title = { Text("Delete question?") },
            text = { Text("This removes the question for everyone synced to this topic.") })
    }
}

@Composable
private fun AnswerCard(a: Answer, accepted: Boolean, isMine: Boolean, onAccept: () -> Unit, onDelete: () -> Unit) {
    val border = if (accepted) Decided else MaterialTheme.colorScheme.outline
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(if (accepted) 2.dp else 1.dp, border, RoundedCornerShape(12.dp)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.authorName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (a.createdAt > 0) MonoLabel(
                DateUtils.getRelativeTimeSpanString(a.createdAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(a.text, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAccept) {
                Icon(if (accepted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                    Modifier.size(16.dp), tint = if (accepted) Decided else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp)); Text(if (accepted) "Accepted" else "Accept")
            }
            Spacer(Modifier.weight(1f))
            if (isMine) IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Delete", Modifier.size(18.dp)) }
        }
    }
}
