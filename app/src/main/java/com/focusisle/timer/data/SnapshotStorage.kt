package com.focusisle.timer.data

interface SnapshotStorage {
    suspend fun read(): AppSnapshot?
    suspend fun write(snapshot: AppSnapshot)
}

class InMemorySnapshotStorage(initial: AppSnapshot? = null) : SnapshotStorage {
    private var value: AppSnapshot? = initial
    var writes: Int = 0
        private set

    override suspend fun read(): AppSnapshot? = value

    override suspend fun write(snapshot: AppSnapshot) {
        value = snapshot
        writes += 1
    }
}
