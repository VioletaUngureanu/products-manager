package com.cosmeticmanager.app.data

import android.content.Context
import com.cosmeticmanager.app.data.local.CosmeticDatabase
import com.cosmeticmanager.app.data.remote.NetworkMonitor
import com.cosmeticmanager.app.data.remote.RemoteModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/**
 * A tiny manual dependency container (Hilt comes later in the course).
 *
 * Builds one shared [SyncingProductRepository] from the Room database, the Retrofit API, the
 * WebSocket client and a network monitor, so every screen observes the SAME offline-first source
 * of truth. [initialize] is called once from [com.cosmeticmanager.app.CosmeticApplication].
 */
object ServiceLocator {

    // Application-scoped: lives as long as the process. Used to share the products Flow, run the
    // outbox sync, and keep the WebSocket subscription alive.
    private val appScope = CoroutineScope(SupervisorJob())

    @Volatile
    private var repository: ProductRepository? = null

    fun initialize(context: Context) {
        if (repository != null) return
        synchronized(this) {
            if (repository == null) {
                val database = CosmeticDatabase.build(context.applicationContext)
                repository = SyncingProductRepository(
                    db = database,
                    api = RemoteModule.api,
                    webSocket = RemoteModule.webSocket,
                    networkMonitor = NetworkMonitor(context.applicationContext),
                    scope = appScope,
                )
            }
        }
    }

    val productRepository: ProductRepository
        get() = repository
            ?: error("ServiceLocator.initialize(context) must be called before use")
}
