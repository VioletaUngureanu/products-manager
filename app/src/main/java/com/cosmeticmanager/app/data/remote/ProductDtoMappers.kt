package com.cosmeticmanager.app.data.remote

import com.cosmeticmanager.app.data.local.ProductEntity
import com.cosmeticmanager.app.domain.Category
import java.time.LocalDate

/**
 * Maps the network [ProductDto] to/from the local [ProductEntity].
 *
 * Dates cross the wire as ISO strings (yyyy-MM-dd); `LocalDate.toString()` already produces that
 * format and `LocalDate.parse` reads it back. Category travels as its enum name.
 */

/**
 * Server product -> local row. If a local row already exists for this server id, pass its local
 * [localId] so the SAME row is reused (never delete+recreate). A row synced from the server is
 * marked `isSynced = true`.
 */
fun ProductDto.toEntity(localId: Long = 0L): ProductEntity =
    ProductEntity(
        id = localId,
        serverId = id,
        name = name,
        description = description,
        category = Category.valueOf(category),
        boughtDate = boughtDate?.let(LocalDate::parse),
        openedDate = openedDate?.let(LocalDate::parse),
        shelfLifeMonths = shelfLifeMonths,
        ingredients = ingredients,
        lastModified = LocalDate.now(),
        serverUpdatedAt = updatedAt,
        isSynced = true,
    )

/** Local row -> write request body (create/update). Sends the known server version as the base. */
fun ProductEntity.toWriteDto(): ProductWriteDto =
    ProductWriteDto(
        name = name,
        description = description,
        category = category.name,
        boughtDate = boughtDate?.toString(),
        openedDate = openedDate?.toString(),
        shelfLifeMonths = shelfLifeMonths,
        ingredients = ingredients,
        baseUpdatedAt = if (serverUpdatedAt == 0L) null else serverUpdatedAt,
    )
