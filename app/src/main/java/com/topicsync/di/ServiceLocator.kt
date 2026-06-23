package com.topicsync.di

import android.content.Context
import androidx.room.Room
import com.topicsync.data.db.AppDatabase
import com.topicsync.data.repo.BlobStore
import com.topicsync.data.repo.ProfileRepository
import com.topicsync.data.repo.TopicRepository
import com.topicsync.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object ServiceLocator {
    lateinit var profiles: ProfileRepository; private set
    lateinit var blobs: BlobStore; private set
    lateinit var topics: TopicRepository; private set
    lateinit var sync: SyncManager; private set
    lateinit var appScope: CoroutineScope; private set

    fun init(context: Context) {
        val app = context.applicationContext
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val db = Room.databaseBuilder(app, AppDatabase::class.java, "topicsync.db")
            .fallbackToDestructiveMigration().build()
        profiles = ProfileRepository(app)
        blobs = BlobStore(app)
        topics = TopicRepository(db.opDao(), db.metaDao(), blobs, profiles)
        sync = SyncManager(app, topics, appScope)
    }
}
