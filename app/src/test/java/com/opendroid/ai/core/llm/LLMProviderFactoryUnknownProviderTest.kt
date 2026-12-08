package com.opendroid.ai.core.llm

import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.opendroid.ai.actions.ActionDispatcher
import com.opendroid.ai.core.agent.ChatErrorPrimaryAction
import com.opendroid.ai.core.agent.ChatErrorUiState
import com.opendroid.ai.core.agent.DeviceStateProvider
import com.opendroid.ai.core.agent.IntentClassifier
import com.opendroid.ai.core.agent.guidance
import com.opendroid.ai.core.agent.primaryAction
import com.opendroid.ai.core.agent.title
import com.opendroid.ai.core.llm.error.LLMError
import com.opendroid.ai.core.llm.error.LLMException
import com.opendroid.ai.core.security.CredentialStoreResult
import com.opendroid.ai.core.security.ProviderCredentialId
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.core.security.ProviderCredentialStore
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.repository.SettingsRepository
import java.nio.file.Files
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A saved provider name this build doesn't know (a provider renamed or removed in a
 * release without a [ProviderCatalog] alias) must fail as a configuration error. It
 * used to fall back to another vendor with the user's key for it, a vendor they never
 * chose (#82). Only OpenRouter exists now, so every other saved name is unknown.
 */
class LLMProviderFactoryUnknownProviderTest {

    private var openRouterRequests = 0

    @Test
    fun `an unknown saved provider fails as misconfigured and never reaches OpenRouter`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val failure = runCatching {
            runBlocking { factory.getActiveProvider().complete(request()) }
        }.exceptionOrNull()

        assertRejectedWithoutOpenRouter(failure)
    }

    @Test
    fun `an unknown saved provider cannot stream either`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val failure = runCatching {
            runBlocking { factory.getActiveProvider().streamComplete(request()).collect {} }
        }.exceptionOrNull()

        assertRejectedWithoutOpenRouter(failure)
    }

    @Test
    fun `an unknown saved provider cannot generate either`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val failure = runCatching {
            runBlocking {
                factory.getActiveProvider().generate(request().messages).collect {}
            }
        }.exceptionOrNull()

        assertRejectedWithoutOpenRouter(failure)
    }

    @Test
    fun `an unknown saved provider also fails when planning`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val failure = runCatching {
            runBlocking {
                factory.getPlanningProviders(emptyList()).single().complete(request())
            }
        }.exceptionOrNull()

        assertRejectedWithoutOpenRouter(failure)
    }

    @Test
    fun `an unknown saved provider reports itself unavailable`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val available = runBlocking { factory.getActiveProvider().isAvailable() }

        assertFalse(available)
        assertEquals(0, openRouterRequests)
    }

    @Test
    fun `the card for an unknown saved provider sends the user to Settings`() {
        val factory = newFactory(savedActiveProvider = "Requesty")

        val failure = runCatching {
            runBlocking { factory.getActiveProvider().complete(request()) }
        }.exceptionOrNull() as LLMException
        val card = ChatErrorUiState.fromException(
            sessionId = "session",
            requestId = "req",
            runId = "run",
            failure = failure
        )

        assertEquals(ChatErrorPrimaryAction.OPEN_SETTINGS, card.primaryAction())
        assertTrue(card.guidance(), card.guidance().contains("Settings"))
        // No vendor was contacted, and resending can't help.
        assertFalse(card.title(), card.title().contains("rejected"))
        assertFalse(failure.retryable)
    }

    private fun assertRejectedWithoutOpenRouter(failure: Throwable?) {
        assertEquals(0, openRouterRequests)
        assertTrue("Expected an LLMException, got $failure", failure is LLMException)
        assertEquals(LLMError.ProviderUnrecognized, (failure as LLMException).error)
    }

    private fun newFactory(savedActiveProvider: String): LLMProviderFactory {
        val settings = newSettingsRepository()
        runBlocking {
            // copy(), not withActiveProvider(): this is data written by another build.
            settings.updateConfig { it.copy(activeProvider = savedActiveProvider) }
        }
        return LLMProviderFactory(
            openRouterProvider = Provider {
                openRouterRequests++
                throw AssertionError("OpenRouter must not be used for an unknown provider")
            },
            settingsRepository = settings,
            actionDispatcher = dagger.Lazy<ActionDispatcher> { throw AssertionError("unused") },
            intentClassifier = dagger.Lazy<IntentClassifier> { throw AssertionError("unused") },
            // Only used to rewrite planning prompts, which this test never sends.
            deviceStateProvider = DeviceStateProvider(ContextWrapper(null))
        )
    }

    private fun request() = LLMRequest(
        systemPrompt = "constant",
        messages = listOf(ChatMessage("1", "ping", ChatMessage.Sender.USER)),
        responseFormat = ResponseFormat.TEXT
    )

    private fun newSettingsRepository() = SettingsRepository(
        dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            produceFile = {
                Files.createTempDirectory("opendroid-factory-test")
                    .resolve("settings.preferences_pb")
                    .toFile()
            }
        ),
        providerCredentialStore = FixedKeyCredentialStore(mapOf("Google Gemini" to "gemini-test-key")),
        runStartupMigration = false
    )

    /** The user has another vendor's key: exactly the situation where the old fallback leaked. */
    private class FixedKeyCredentialStore(
        private val keys: Map<String, String>
    ) : ProviderCredentialStore {
        override val recoveryState: StateFlow<ProviderCredentialRecoveryState> =
            MutableStateFlow(ProviderCredentialRecoveryState.Ready)

        override fun read(credential: ProviderCredentialId): CredentialStoreResult<String?> =
            CredentialStoreResult.Success(null)

        override fun readProviderApiKeys(): CredentialStoreResult<Map<String, String>> =
            CredentialStoreResult.Success(keys)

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
