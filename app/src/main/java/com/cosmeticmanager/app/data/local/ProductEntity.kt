package com.cosmeticmanager.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.cosmeticmanager.app.domain.Category
import java.time.LocalDate

/**
 * The Room table row for one cosmetic product (L07 `@Entity`).
 *
 * This is the *storage* shape, deliberately separate from the domain [com.cosmeticmanager.app.domain.CosmeticProduct]:
 * the UI and ViewModels keep depending on the domain model, and [ProductMappers] converts between
 * the two. Keeping them apart means a future schema change (a new column, a renamed field) touches
 * only this file and the mapper, never the UI.
 *
 * Types stored: Room/SQLite handles primitives directly. [LocalDate] and [Category] are stored via
 * the `@TypeConverters` in [Converters] (dates as epoch-day Long, category as its enum name).
 */
@Entity(tableName = "products")
data class ProductEntity(
    // autoGenerate = true: the database assigns the LOCAL primary key. This is the row's identity
    // inside the device DB and never leaves it. The SERVER id lives in [serverId] below.
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    // The id the SERVER assigned to this product, or null if it was created offline and has not
    // yet been pushed (the server owns this id; the user never sees it). Once sync assigns it, the
    // local row keeps the same local id and simply gains its serverId — the row is reused.
    val serverId: Long? = null,

    val name: String,
    val description: String,
    val category: Category,
    val boughtDate: LocalDate?,
    val openedDate: LocalDate?,
    val shelfLifeMonths: Int,
    val ingredients: String,

    val lastModified: LocalDate,
    // The server's updatedAt for this product (epoch millis), used for Last-Write-Wins. 0 until the
    // server has ever confirmed the row.
    val serverUpdatedAt: Long = 0L,
    // False while this row has a local change the server has not confirmed yet (L07 pendingSync).
    // The UI shows a "waiting to sync" marker for these rows.
    val isSynced: Boolean,
)
