package com.focusisle.timer.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.focusIsleDataStore by preferencesDataStore(name = "focus_isle_store")

class DataStoreSnapshotStorage(context: Context) : SnapshotStorage {
    private val dataStore = context.applicationContext.focusIsleDataStore
    private val snapshotKey = stringPreferencesKey("snapshot_v1")

    override suspend fun read(): AppSnapshot? {
        val preferences = dataStore.data.first()
        return SnapshotCodec.decode(preferences[snapshotKey])
    }

    override suspend fun write(snapshot: AppSnapshot) {
        val encoded = SnapshotCodec.encode(snapshot)
        dataStore.edit { preferences -> preferences[snapshotKey] = encoded }
    }
}
