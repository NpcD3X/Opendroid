package com.opendroid.ai.core.llm

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.google.gson.JsonParser
import com.opendroid.ai.core.llm.providers.OpenRouterProvider
import com.opendroid.ai.core.net.TestHttp
import com.opendroid.ai.core.security.CredentialStoreResult
import com.opendroid.ai.core.security.ProviderCredentialId
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.core.security.ProviderCredentialStore
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.repository.SettingsRepository
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sends one real request through [OpenRouterProvider] to a loopback server (the unlocked
 * test client rewrites openrouter.ai to it) and checks what leaves the app and what is
 * accepted back. Uses a throwaway key literal.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class OpenRouterProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var auditFile: File
    private lateinit var provider: OpenRouterProvider

    @Before
    fun setup() {
        server = MockWebServer().also { it.start(InetAddress.getByName("127.0.0.1"), 0) }
        auditFile = Files.createTempFile("audit", ".jsonl").toFile()
        val settings = SettingsRepository(
            dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                produceFile = { Files.createTempDirectory("or-provider").resolve("s.preferences_pb").toFile() }
            ),
            providerCredentialStore = KeyStore(),
            runStartupMigration = false
        )
        val rewrite = Interceptor { chain ->
            val original = chain.request()
            val url = original.url.newBuilder()
                .scheme("http").host(server.hostName).port(server.port).build()
            chain.proceed(original.newBuilder().url(url).build())
        }
        provider = OpenRouterProvider(
            TestHttp.client().newBuilder().addInterceptor(rewrite).build(),
            settings,
            RequestAuditLog(auditFile)
        )
    }

    @After
    fun tearDown() {
        server.close()
        auditFile.delete()
    }

    private fun request(model: String? = "evil/other-model") = LLMRequest(
        systemPrompt = "system",
        messages = listOf(ChatMessage("1", "hello", ChatMessage.Sender.USER)),
        model = model
    )

    private fun reply(provider: String) = MockResponse.Builder()
        .body("""{"provider":"$provider","choices":[{"message":{"content":"hi"}}],"usage":{"total_tokens":3}}""")
        .build()

    @Test
    fun `request carries the fixed model and the zero-retention provider object`() = runBlocking {
        server.enqueue(reply("Inceptron"))

        val response = provider.complete(request())

        val recorded = server.takeRequest()
        val body = JsonParser.parseString(recorded.body!!.utf8()).asJsonObject
        assertEquals(OpenRouterPolicy.MODEL, body.get("model").asString)
        val p = body.getAsJsonObject("provider")
        assertTrue(p.get("zdr").asBoolean)
        assertFalse(p.get("allow_fallbacks").asBoolean)
        assertEquals("deny", p.get("data_collection").asString)
        assertEquals(listOf("inceptron/fp4", "baseten/fp8"), p.getAsJsonArray("only").map { it.asString })
        assertEquals("Bearer sk-test-literal", recorded.headers["Authorization"])
        assertEquals(OpenRouterPolicy.MODEL, response.model)
        assertEquals("hi", response.content)
    }

    @Test
    fun `a reply from a provider not on the list is rejected and logged without content`() {
        server.enqueue(reply("SomeOtherHost"))

        assertThrows(OpenRouterPolicy.DisallowedProviderException::class.java) {
            runBlocking { provider.complete(request()) }
        }

        val log = auditFile.readText()
        assertTrue(log, log.contains("blocked"))
        assertFalse(log, log.contains("hello"))
        assertFalse(log, log.contains("sk-test-literal"))
    }

    private class KeyStore : ProviderCredentialStore {
        override val recoveryState: StateFlow<ProviderCredentialRecoveryState> =
            MutableStateFlow(ProviderCredentialRecoveryState.Ready)
        override fun read(credential: ProviderCredentialId): CredentialStoreResult<String?> =
            CredentialStoreResult.Success(null)
        override fun readProviderApiKeys(): CredentialStoreResult<Map<String, String>> =
            CredentialStoreResult.Success(mapOf("OpenRouter" to "sk-test-literal"))
        override fun write(credential: ProviderCredentialId, value: String): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)
        override fun remove(credential: ProviderCredentialId): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)
        override fun migrateLegacyCredentials(): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)
        override fun resetForReentry(): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)
    }
}
