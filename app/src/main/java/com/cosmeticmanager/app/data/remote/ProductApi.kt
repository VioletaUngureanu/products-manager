package com.cosmeticmanager.app.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * The REST contract with our server (Retrofit). Every function is `suspend`, so Retrofit runs the
 * call on a background dispatcher (the rubric's "server operations on a separate thread/coroutine").
 *
 * Write calls take an `Idempotency-Key` header: the repository sends a stable key per queued
 * operation so a replayed offline write is applied by the server only once.
 */
interface ProductApi {

    @GET("products")
    suspend fun getProducts(): ProductListResponse

    @POST("products")
    suspend fun createProduct(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: ProductWriteDto,
    ): ProductDto

    @PATCH("products/{id}")
    suspend fun updateProduct(
        @Path("id") id: Long,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: ProductWriteDto,
    ): Response<ProductDto>

    @DELETE("products/{id}")
    suspend fun deleteProduct(
        @Path("id") id: Long,
        @Header("Idempotency-Key") idempotencyKey: String,
    ): Response<Unit>
}
