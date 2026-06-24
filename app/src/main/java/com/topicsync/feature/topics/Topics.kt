package com.topicsync.feature.topics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.topicsync.core.model.Role
import com.topicsync.core.model.TopicMeta
import com.topicsync.di.ServiceLocator
import com.topicsync.ui.components.*
import com.topicsync.ui.theme.Decided
import com.topicsync.ui.theme.Accent
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TopicsViewModel : ViewModel() {
    private val repo = ServiceLocator.topics
    private val sync = ServiceLocator.sync
    private val started = HashSet<String>()

    val metas = repo.observeMetas().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            metas.collect { list ->
                list.forEach { if (started.add(it.topicId)) sync.startTopic(it.topicId, it.code) }
            }
        }
    }

    fun createTopic(heading: String, sub: String, onOpen: (String) -> Unit) = viewModelScope.launch {
        val id = repo.createTopic(heading.trim(), sub.trim())
        repo.codeFor(id)?.let { sync.startTopic(id, it) }
        onOpen(id)
    }

    fun joinTopic(code: String, host: String?) = viewModelScope.launch {
        val c = code.trim().uppercase()
        val id = repo.joinTopic(c)
        if (!host.isNullOrBlank()) sync.connectTo(host.trim(), id, c) else sync.startTopic(id, c)
    }
}

@Composable
fun TopicsScreen(onOpen: (String) -> Unit, onProfile: () -> Unit, vm: TopicsViewModel = viewModel()) {
    val metas by vm.metas.collectAsStateWithLifecycle()
    var showNew by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(eyebrow = "TopicSync", title = "Your topics", trailing = {
            IconButton(onClick = onProfile) { Icon(Icons.Default.Person, "Profile") }
        })
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { showNew = true }, modifier = Modifier.weight(1f)) { Text("New topic") }
            OutlinedButton(onClick = { showJoin = true }, modifier = Modifier.weight(1f)) { Text("Join by code") }
        }
        if (metas.isEmpty()) {
            CenterMessage("No topics yet. Create one or join with a code.")
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(metas, key = { it.topicId }) { m -> TopicCard(m) { onOpen(m.topicId) } }
            }
        }
    }

    if (showNew) NewTopicDialog(onDismiss = { showNew = false }, onCreate = { h, s ->
        showNew = false; vm.createTopic(h, s, onOpen)
    })
    if (showJoin) JoinDialog(onDismiss = { showJoin = false }, onJoin = { c, h -> showJoin = false; vm.joinTopic(c, h) })
}

@Composable
private fun TopicCard(m: TopicMeta, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.heading.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium)
            if (m.sub.isNotBlank()) Text(m.sub, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (m.role == Role.CREATOR) Pill("creator", Color.White, Decided)
                else Pill("enrolled", Color.White, Accent)
                MonoLabel("code ${m.code}")
            }
        }
    }
}

@Composable
private fun NewTopicDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var heading by remember { mutableStateOf("") }
    var sub by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onCreate(heading, sub) }, enabled = heading.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("New topic") },
        text = {
            Column {
                OutlinedTextField(heading, { heading = it }, label = { Text("Main heading") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(sub, { sub = it }, label = { Text("Subheading") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
    )
}

@Composable
private fun JoinDialog(onDismiss: () -> Unit, onJoin: (String, String?) -> Unit) {
    var code by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onJoin(code, host) }, enabled = code.isNotBlank()) { Text("Join") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Join a topic") },
        text = {
            Column {
                Text("Enter the topic code from a device that has this topic, on the same Wi‑Fi.",
                    style = MaterialTheme.typography.bodyMedium, color = com.topicsync.ui.theme.Muted)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(code, { code = it.uppercase() }, label = { Text("Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text("If auto‑discovery doesn't find it (some Wi‑Fi blocks it), open the topic on the host device, read its address, and type it here.",
                    style = MaterialTheme.typography.bodyMedium, color = com.topicsync.ui.theme.Muted)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(host, { host = it }, label = { Text("Host address (optional, e.g. 192.168.1.5)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
    )
}
