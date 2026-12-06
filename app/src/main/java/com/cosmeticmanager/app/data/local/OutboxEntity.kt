package com.cosmeticmanager.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** The three kinds of write we may need to replay to the server. */
enum class OutboxType { CREATE, UPDATE, DELETE }

/**
 * One pending write that still has to reach the server (L07 outbox pattern).
 *
 * When the user creates/updates/deletes while offline (or the request fails), we write the change
 * to the local DB **and** append an outbox row in the same transaction. A background sync later
 * replays these rows oldest-first; each carries a stable [idempotencyKey] sent as the
 * `Idempotency-Key` header, so a retry after a timeout is applied by the server only once.
 *
 * [localProductId] points at the local product row this operation concerns. For a DELETE we also
 * keep [serverId] because the local row may already be gone by replay time.
 */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true)
    val seq: Long = 0L,
    val type: OutboxType,
    val localProductId: Long,
    val serverId: Long?,
    val idempotencyKey: String,
    val createdAt: Long,
)
