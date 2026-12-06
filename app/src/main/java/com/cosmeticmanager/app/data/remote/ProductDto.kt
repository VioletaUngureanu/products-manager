package com.cosmeticmanager.app.data.remote

import kotlinx.serialization.Serializable

/**
 * The JSON shape exchanged with the server. Kept separate from both the Room entity and the domain
 * model so the wire format can evolve independently (clean layering).
 *
 * Dates are sent as ISO strings (yyyy-MM-dd) or null; the server echoes them back. `id` and
 * `updatedAt` are owned by the server — the client omits `id` on create.
 */
@Serializable
data class ProductDto(
    val id: Long? = null,
    val name: String,
    val description: String = "",
    val category: String,
    val boughtDate: String? = null,
    val openedDate: String? = null,
    val shelfLifeMonths: Int,
    val ingredients: String = "",
    val updatedAt: Long = 0L,
)

/** Request body for create/update. Includes the client's base version for Last-Write-Wins. */
@Serializable
data class ProductWriteDto(
    val name: String,
    val description: String = "",
    val category: String,
    val boughtDate: String? = null,
    val openedDate: String? = null,
    val shelfLifeMonths: Int,
    val ingredients: String = "",
    val baseUpdatedAt: Long? = null,
)

/** The `{ products: [...] }` envelope returned by GET /products. */
@Serializable
data class ProductListResponse(
    val products: List<ProductDto> = emptyList(),
)
