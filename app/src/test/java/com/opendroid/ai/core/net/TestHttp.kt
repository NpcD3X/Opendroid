package com.opendroid.ai.core.net

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Unlocked client for tests that talk to a loopback MockWebServer. Never used in main code. */
object TestHttp {
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
}
