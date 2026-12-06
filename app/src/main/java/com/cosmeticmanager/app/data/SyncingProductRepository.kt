package com.cosmeticmanager.app.data

import android.util.Log
import androidx.room.withTransaction
import com.cosmeticmanager.app.data.local.CosmeticDatabase
import com.cosmeticmanager.app.data.local.OutboxEntity
import com.cosmeticmanager.app.data.local.OutboxType
import com.cosmeticmanager.app.data.local.ProductEntity
import com.cosmeticmanager.app.data.local.toDomain
import com.cosmeticmanager.app.data.remote.NetworkMonitor
import com.cosmeticmanager.app.data.remote.ProductApi
import com.cosmeticmanager.app.data.remote.ProductWebSocket
import com.cosmeticmanager.app.data.remote.ServerEvent
import com.cosmeticmanager.app.data.remote.toEntity
import com.cosmeticmanager.app.data.remote.toWriteDto
import com.cosmeticmanager.app.domain.CosmeticProduct
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.UUID

/**
 * Offline-first repository (L07). The **local Room DB is the single source of truth the UI reads**,
 * so the list, create, update and delete all work offline. Writes go to the DB first, then an
 * outbox row is appended in the same transaction; a background sync later replays the outbox to the
 * server. A WebSocket applies live server changes into the DB so the UI updates without polling.
 *
 * Every public operation emits a client debug log (`Log.d`) and returns a [Result] so the UI can
 * show a friendly message on failure (never a raw server/exception string).
 */
class SyncingProductRepository(
    private val db: CosmeticDatabase,
    private val api: ProductApi,
    private val webSocket: ProductWebSocket,
    networkMonitor: NetworkMonitor,
    private val scope: CoroutineScope,
) : ProductRepository {

    private val productDao = db.productDao()
    private val outboxDao = db.outboxDao()

    // One replay at a time, so concurrent triggers (reconnect + a fresh edit) don't double-send.
    private val syncMutex = Mutex()

    override val products: StateFlow<List<CosmeticProduct>> =
        productDao.observeAll()
            .map { entities -> entities.map { it.toDomain() } }
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    init {
        // 1) Pull the current server list once at startup (reused for the app's lifetime via the
        //    Flow above); if offline this fails quietly and the cached DB rows are shown.
        scope.launch { refreshFromServer() }
        // 2) Apply live server changes as they arrive.
        scope.launch {
            webSocket.events().collect { applyServerEvent(it) }
        }
        // 3) Replay the outbox whenever the network comes back.
        scope.launch {
            networkMonitor.isOnline.filter { it }.collect {
                Log.d(TAG, "Network available -> syncing outbox")
                sync()
            }
        }
    }

    override suspend fun getById(id: Long): CosmeticProduct? =
        runCatching { productDao.getById(id)?.toDomain() }
            .onFailure { Log.e(TAG, "getById($id) failed", it) }
            .getOrNull()

    override suspend fun add(product: CosmeticProduct): Result<CosmeticProduct> = runCatching {
        Log.d(TAG, "add(${product.name})")
        val entity = ProductEntity(
            id = 0L,
            serverId = null,
            name = product.name,
            description = product.description,
            category = product.category,
            boughtDate = product.boughtDate,
            openedDate = product.openedDate,
            shelfLifeMonths = product.shelfLifeMonths,
            ingredients = product.ingredients,
            lastModified = LocalDate.now(),
            serverUpdatedAt = 0L,
            isSynced = false,
        )
        // DB-first + outbox in ONE transaction: a crash never leaves a saved row with no pending op.
        val localId = db.withTransaction {
            val newId = productDao.insert(entity)
            outboxDao.insert(
                OutboxEntity(
                    type = OutboxType.CREATE,
                    localProductId = newId,
                    serverId = null,
                    idempotencyKey = UUID.randomUUID().toString(),
                    createdAt = System.currentTimeMillis(),
                ),
            )
            newId
        }
        scope.launch { sync() }
        entity.copy(id = localId).toDomain()
    }.onFailure { Log.e(TAG, "add failed", it) }

    override suspend fun update(product: CosmeticProduct): Result<Unit> = runCatching {
        Log.d(TAG, "update(local id=${product.id})")
        db.withTransaction {
            val existing = productDao.getById(product.id)
                ?: error("Product ${product.id} no longer exists")
            productDao.update(
                existing.copy(
                    name = product.name,
                    description = product.description,
                    category = product.category,
                    boughtDate = product.boughtDate,
                    openedDate = product.openedDate,
                    shelfLifeMonths = product.shelfLifeMonths,
                    ingredients = product.ingredients,
                    lastModified = LocalDate.now(),
                    isSynced = false,
                ),
            )
            outboxDao.insert(
                OutboxEntity(
                    type = OutboxType.UPDATE,
                    localProductId = product.id,
                    serverId = existing.serverId,
                    idempotencyKey = UUID.randomUUID().toString(),
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        scope.launch { sync() }
        Unit // make the runCatching block produce Result<Unit>, not Result<Job>
    }.onFailure { Log.e(TAG, "update failed", it) }

    override suspend fun delete(id: Long): Result<Unit> = runCatching {
        Log.d(TAG, "delete(local id=$id)")
        db.withTransaction {
            val existing = productDao.getById(id)
            // Remove locally now (offline-capable); queue a server delete if it was ever synced.
            productDao.deleteById(id)
            if (existing?.serverId != null) {
                outboxDao.insert(
                    OutboxEntity(
                        type = OutboxType.DELETE,
                        localProductId = id,
                        serverId = existing.serverId,
                        idempotencyKey = UUID.randomUUID().toString(),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
        scope.launch { sync() }
        Unit // make the runCatching block produce Result<Unit>, not Result<Job>
    }.onFailure { Log.e(TAG, "delete failed", it) }

    // --- sync internals ---

    /** Pull the full server list and merge it into the DB (never overwriting unsynced local rows). */
    private suspend fun refreshFromServer() {
        runCatching {
            Log.d(TAG, "refreshFromServer()")
            val response = api.getProducts()
            db.withTransaction {
                for (dto in response.products) {
                    val serverId = dto.id ?: continue
                    val existing = productDao.getByServerId(serverId)
                    when {
                        // Row with a local unsynced edit: keep the user's change, don't overwrite.
                        existing != null && !existing.isSynced -> Unit
                        // Known row: update it in place (same local id) — never delete+recreate.
                        existing != null -> productDao.update(dto.toEntity(localId = existing.id))
                        // New to this device: insert it.
                        else -> productDao.insert(dto.toEntity())
                    }
                }
            }
        }.onFailure { Log.d(TAG, "refreshFromServer skipped (offline?): ${it.message}") }
    }

    /** Replay queued operations oldest-first, each with its idempotency key. */
    private suspend fun sync() = syncMutex.withLock {
        val pending = runCatching { outboxDao.pending() }.getOrElse {
            Log.e(TAG, "reading outbox failed", it); return@withLock
        }
        for (op in pending) {
            val ok = runCatching { replay(op) }
                .onFailure { Log.d(TAG, "replay stopped (op ${op.seq}): ${it.message}") }
                .getOrDefault(false)
            if (!ok) break // stop on first failure (likely offline); keep order, retry later
        }
    }

    private suspend fun replay(op: OutboxEntity): Boolean {
        when (op.type) {
            OutboxType.CREATE -> {
                val local = productDao.getById(op.localProductId) ?: run {
                    outboxDao.delete(op); return true // row gone (deleted before sync)
                }
                val dto = api.createProduct(op.idempotencyKey, local.toWriteDto())
                db.withTransaction {
                    productDao.update(
                        local.copy(serverId = dto.id, serverUpdatedAt = dto.updatedAt, isSynced = true),
                    )
                    outboxDao.delete(op)
                }
                Log.d(TAG, "replay CREATE -> serverId=${dto.id}")
            }

            OutboxType.UPDATE -> {
                val local = productDao.getById(op.localProductId) ?: run {
                    outboxDao.delete(op); return true
                }
                val serverId = local.serverId ?: run {
                    // Not created on the server yet; a later CREATE op will handle it.
                    outboxDao.delete(op); return true
                }
                val response = api.updateProduct(serverId, op.idempotencyKey, local.toWriteDto())
                when {
                    response.isSuccessful -> {
                        response.body()?.let { dto ->
                            db.withTransaction {
                                productDao.update(
                                    local.copy(serverUpdatedAt = dto.updatedAt, isSynced = true),
                                )
                                outboxDao.delete(op)
                            }
                        }
                        Log.d(TAG, "replay UPDATE ok serverId=$serverId")
                    }
                    response.code() == 409 -> {
                        // Last-Write-Wins: the server copy is newer. Refresh and drop our edit.
                        Log.d(TAG, "replay UPDATE conflict (409) serverId=$serverId -> server wins")
                        outboxDao.delete(op)
                        refreshFromServer()
                    }
                    else -> error("update failed: HTTP ${response.code()}")
                }
            }

            OutboxType.DELETE -> {
                val serverId = op.serverId ?: run { outboxDao.delete(op); return true }
                val response = api.deleteProduct(serverId, op.idempotencyKey)
                if (response.isSuccessful || response.code() == 404) {
                    outboxDao.delete(op)
                    Log.d(TAG, "replay DELETE ok serverId=$serverId")
                } else {
                    error("delete failed: HTTP ${response.code()}")
                }
            }
        }
        return true
    }

    /** Apply a live WebSocket event into the local DB (skips rows with a pending local edit). */
    private suspend fun applyServerEvent(event: ServerEvent) {
        runCatching {
            when (event) {
                is ServerEvent.Created -> upsertFromServer(event.product)
                is ServerEvent.Updated -> upsertFromServer(event.product)
                is ServerEvent.Deleted -> {
                    val existing = productDao.getByServerId(event.serverId)
                    // Only drop it locally if our copy is in sync (don't discard a pending local edit).
                    if (existing != null && existing.isSynced) {
                        productDao.deleteByServerId(event.serverId)
                        Log.d(TAG, "WS applied Deleted serverId=${event.serverId}")
                    }
                }
            }
        }.onFailure { Log.e(TAG, "applyServerEvent failed", it) }
    }

    /** Insert or update a product coming from the server, protecting a pending local edit. */
    private suspend fun upsertFromServer(dto: com.cosmeticmanager.app.data.remote.ProductDto) {
        val serverId = dto.id ?: return
        db.withTransaction {
            val existing = productDao.getByServerId(serverId)
            when {
                existing != null && !existing.isSynced -> Unit
                existing != null -> productDao.update(dto.toEntity(localId = existing.id))
                else -> productDao.insert(dto.toEntity())
            }
        }
        Log.d(TAG, "WS upserted serverId=$serverId")
    }

    private companion object {
        const val TAG = "ProductRepository"
    }
}
