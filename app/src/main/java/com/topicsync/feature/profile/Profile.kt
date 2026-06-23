package com.topicsync.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.topicsync.core.model.Profile
import com.topicsync.di.ServiceLocator
import com.topicsync.feature.onboarding.PROFILE_COLORS
import com.topicsync.ui.components.MonoLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel : ViewModel() {
    private val profiles = ServiceLocator.profiles
    val profile = profiles.profile.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun save(name: String, color: Long) = viewModelScope.launch { profiles.update(name.trim(), color, profile.value?.avatarPath) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit, vm: ProfileViewModel = viewModel()) {
    val p: Profile? by vm.profile.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        TopAppBar(title = { Text("Profile") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        })
    }) { pad ->
        val prof = p ?: return@Scaffold
        var name by remember(prof.displayName) { mutableStateOf(prof.displayName) }
        var color by remember(prof.color) { mutableStateOf(prof.color) }
        Column(Modifier.padding(pad).padding(20.dp)) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color(color)), contentAlignment = Alignment.Center) {
                Text(name.firstOrNull()?.uppercase() ?: "?", color = Color.White)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display name") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Text("Color", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PROFILE_COLORS.forEach { c ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                        .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                        .clickable { color = c })
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = { vm.save(name, color) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Save")
            }
            Spacer(Modifier.height(20.dp))
            MonoLabel("IDENTITY")
            Text("user ${prof.userId.take(10)}…", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("device ${prof.actorId.take(10)}…", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
