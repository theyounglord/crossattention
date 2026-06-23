package com.topicsync

import android.app.Application
import com.topicsync.di.ServiceLocator

class TopicSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
    }
}
