package com.focusisle.timer.data

import kotlinx.serialization.json.Json

object SnapshotCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: AppSnapshot): String = json.encodeToString(AppSnapshot.serializer(), snapshot)

    fun decode(raw: String?): AppSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(AppSnapshot.serializer(), raw) }.getOrNull()
    }
}
