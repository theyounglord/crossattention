package com.topicsync

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.topicsync.ui.nav.AppRoot
import com.topicsync.ui.theme.TopicSyncTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { requestPermissions(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES), 1) }
        }
        setContent { TopicSyncTheme { AppRoot() } }
    }
}
