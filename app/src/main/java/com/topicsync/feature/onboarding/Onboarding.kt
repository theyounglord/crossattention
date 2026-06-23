package com.topicsync.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.topicsync.di.ServiceLocator
import com.topicsync.ui.components.MonoLabel
import kotlinx.coroutines.launch

val PROFILE_COLORS = listOf(0xFF4338CA, 0xFF0D9488, 0xFFB45309, 0xFFBE123C, 0xFF7C3AED, 0xFF15803D, 0xFF0891B2)

class OnboardingViewModel : ViewModel() {
    private val profiles = ServiceLocator.profiles
    fun create(name: String, color: Long, onDone: () -> Unit) = viewModelScope.launch {
        profiles.create(name.trim(), color, null); onDone()
    }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = viewModel()) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(PROFILE_COLORS.first()) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(60.dp).clip(CircleShape).background(Color(color)), contentAlignment = Alignment.Center) {
                Text(name.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(18.dp))
            MonoLabel("WELCOME", MaterialTheme.colorScheme.primary)
            Text("Create your profile", style = MaterialTheme.typography.headlineSmall)
            Text("Your name and color appear next to your questions, answers and cheers.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display name") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Text("Pick a color", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PROFILE_COLORS.forEach { c ->
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                        .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                        .clickable { color = c })
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = { vm.create(name, color, onDone) }, enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Get started", fontWeight = FontWeight.Bold)
            }
        }
    }
}
