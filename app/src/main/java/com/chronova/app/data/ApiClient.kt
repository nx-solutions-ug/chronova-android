package com.chronova.app.data

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private var cached: Pair<String, ChronovaApiService>? = null

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }

    private val httpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun createRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    private fun ensureTrailingSlash(url: String): String {
        return if (url.endsWith("/")) url else "$url/"
    }

    /**
     * The service for exactly this server. There is no "current" server here on purpose: the
     * caller names it with every request, so a key can never go to a server set earlier.
     */
    @Synchronized
    fun serviceFor(baseUrl: String): ChronovaApiService {
        val normalizedUrl = ensureTrailingSlash(baseUrl)
        cached?.let { (url, service) -> if (url == normalizedUrl) return service }
        return createRetrofit(normalizedUrl).create(ChronovaApiService::class.java)
            .also { cached = normalizedUrl to it }
    }
}
