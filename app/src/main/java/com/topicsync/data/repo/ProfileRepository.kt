package com.topicsync.data.repo

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.topicsync.core.crdt.Ulid
import com.topicsync.core.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.profileStore by preferencesDataStore("profile")

/** The local user identity, created at onboarding before the app is used. */
class ProfileRepository(private val context: Context) {
    private object K {
        val USER = stringPreferencesKey("userId")
        val ACTOR = stringPreferencesKey("actorId")
        val NAME = stringPreferencesKey("displayName")
        val COLOR = longPreferencesKey("color")
        val AVATAR = stringPreferencesKey("avatarPath")
    }

    val profile: Flow<Profile?> = context.profileStore.data.map { p ->
        val user = p[K.USER] ?: return@map null
        Profile(user, p[K.ACTOR] ?: user, p[K.NAME] ?: "", p[K.COLOR] ?: 0xFF4338CA, p[K.AVATAR])
    }

    suspend fun current(): Profile? = profile.first()

    suspend fun create(displayName: String, color: Long, avatarPath: String?) {
        context.profileStore.edit {
            if (it[K.USER] == null) it[K.USER] = Ulid.new()
            if (it[K.ACTOR] == null) it[K.ACTOR] = Ulid.new()
            it[K.NAME] = displayName
            it[K.COLOR] = color
            if (avatarPath != null) it[K.AVATAR] = avatarPath
        }
    }

    suspend fun update(displayName: String, color: Long, avatarPath: String?) = create(displayName, color, avatarPath)
}
