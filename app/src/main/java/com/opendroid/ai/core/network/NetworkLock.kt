package com.opendroid.ai.core.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException

/**
 * The one place that decides which hosts this app may talk to.
 * Anything else is refused before a connection is opened. Changing this list
 * needs a reviewed PR; nothing in the app can add to it at runtime.
 */
object NetworkLock {
    val ALLOWED_HOSTS: Set<String> = setOf("openrouter.ai")

    fun isAllowed(scheme: String, host: String): Boolean =
        scheme == "https" && host.lowercase() in ALLOWED_HOSTS

    class BlockedHostException(host: String) :
        IOException("Blocked: this app may only connect to OpenRouter (refused host: $host)")

    val interceptor = Interceptor { chain ->
        val url = chain.request().url
        if (!isAllowed(url.scheme, url.host)) throw BlockedHostException(url.host)
        chain.proceed(chain.request())
    }

    /** Also guards redirects, which pass through network interceptors. */
    fun apply(builder: OkHttpClient.Builder): OkHttpClient.Builder =
        builder.addInterceptor(interceptor)
            .addNetworkInterceptor(interceptor)

    fun newClient(): OkHttpClient = apply(OkHttpClient.Builder()).build()
}
