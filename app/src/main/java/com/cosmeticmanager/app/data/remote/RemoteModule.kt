package com.cosmeticmanager.app.data.remote

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit

/**
 * Builds the networking stack: a shared OkHttp client (used by both Retrofit and the WebSocket),
 * a Retrofit instance with the kotlinx.serialization JSON converter, and the WebSocket client.
 *
 * Base URL `10.0.2.2` is the Android emulator's alias for the host machine, where the Node server
 * runs on port 3000. On a physical device, replace it with the host's LAN IP.
 */
object RemoteModule {

    // Centralised so the server address is defined once (no magic strings scattered around).
    const val BASE_URL = "http://10.0.2.2:3000/"
    const val WS_URL = "ws://10.0.2.2:3000/ws"

    val json: Json = Json {
        ignoreUnknownKeys = true // tolerate extra server fields without crashing
        explicitNulls = false    // omit null fields on write (e.g. optional dates)
    }

    private val httpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY // client debug logs for every request/response
        }
        OkHttpClient.Builder()
            .addInterceptor(logging)
            .build()
    }

    val api: ProductApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ProductApi::class.java)
    }

    val webSocket: ProductWebSocket by lazy {
        ProductWebSocket(httpClient, WS_URL, json)
    }
}
