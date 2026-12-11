package com.opendroid.ai.ui.viewmodel

import android.content.Context
import android.os.Looper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.core.security.BiometricGate
import com.opendroid.ai.core.security.CredentialStoreResult
import com.opendroid.ai.core.security.FakeBiometricGate
import com.opendroid.ai.core.security.GateResult
import com.opendroid.ai.core.security.ProviderCredentialId
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.core.security.ProviderCredentialStore
import com.opendroid.ai.data.repository.SettingsRepository
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drives the real ViewModel against a real DataStore. The ViewModel's coroutines run on the
 * paused Robolectric main looper, so the test advances that clock past the 1 s key debounce
 * and waits for the writes, which run on the IO dispatcher.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SettingsViewModelApiKeyTest {

    private lateinit var context: Context
    private lateinit var settings: SettingsRepository
    private val store = RecordingCredentialStore()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        settings = SettingsRepository(
            dataStore = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                produceFile = {
                    Files.createTempDirectory("opendroid-settings-vm-test")
                        .resolve("settings.preferences_pb")
                        .toFile()
                }
            ),
            providerCredentialStore = store,
            runStartupMigration = false
        )
    }

    @Test
    fun `a typed key is not saved until typing pauses, then is saved once`() {
        val viewModel = viewModel()

        viewModel.updateApiKey("OpenRouter", "sk-test-1")
        pump(Duration.ofMillis(300))
        Thread.sleep(50)
        assertFalse("saved before the debounce", store.writtenValues().contains("sk-test-1"))

        pumpUntil("key saved") { store.writtenValues().contains("sk-test-1") }
    }

    @Test
    fun `a denied fingerprint does not save the key`() {
        val gate = FakeBiometricGate(GateResult.Denied("No fingerprint, so I won't do this."))
        val viewModel = viewModel(gate)

        viewModel.updateApiKey("OpenRouter", "sk-refused")
        pumpUntil("denial reported") { viewModel.gateMessage.value != null }
        pumpUntil("key reverted") { viewModel.llmConfig.value.apiKeys["OpenRouter"].isNullOrEmpty() }
        Thread.sleep(100)

        assertFalse(store.writtenValues().contains("sk-refused"))
        assertEquals(1, gate.calls)
        assertEquals("No fingerprint, so I won't do this.", viewModel.gateMessage.value)
        assertTrue(viewModel.llmConfig.value.apiKeys["OpenRouter"].isNullOrEmpty())
    }

    @Test
    fun `a denied fingerprint does not clear the key`() {
        val gate = FakeBiometricGate(GateResult.Denied("No fingerprint, so I won't do this."))
        val viewModel = viewModel(gate)

        viewModel.resetProviderCredentialsForReentry()
        pumpUntil("denial reported") { viewModel.gateMessage.value != null }
        Thread.sleep(50)

        assertEquals(0, store.resetCalls)
        assertEquals(1, gate.calls)
        assertEquals("No fingerprint, so I won't do this.", viewModel.gateMessage.value)
    }

    @Test
    fun `a denied fingerprint does not open the settings tab`() {
        val gate = FakeBiometricGate(GateResult.Denied("No fingerprint, so I won't do this."))
        val viewModel = viewModel(gate)
        var opened = false
        var denied: String? = null

        viewModel.authorizeSettingsEntry(onAllowed = { opened = true }, onDenied = { denied = it })
        pumpUntil("denial reported") { denied != null }
        Thread.sleep(50)

        assertFalse(opened)
        assertEquals("No fingerprint, so I won't do this.", denied)
        assertEquals(1, gate.calls)
    }

    @Test
    fun `a denied fingerprint does not run a connection test`() {
        val gate = FakeBiometricGate(GateResult.Denied("No fingerprint, so I won't do this."))
        val viewModel = viewModel(gate)

        viewModel.testConnection("OpenRouter")
        pumpUntil("denial reported") { viewModel.gateMessage.value != null }
        Thread.sleep(50)

        assertEquals(1, gate.calls)
        assertEquals("No fingerprint, so I won't do this.", viewModel.gateMessage.value)
    }

    @Test
    fun `typing quickly saves only the last value`() {
        val viewModel = viewModel()

        viewModel.updateApiKey("OpenRouter", "sk-a")
        pump(Duration.ofMillis(200))
        viewModel.updateApiKey("OpenRouter", "sk-ab")
        pump(Duration.ofMillis(200))
        viewModel.updateApiKey("OpenRouter", "sk-abc")

        pumpUntil("last key saved") { store.writtenValues().contains("sk-abc") }
        pump(Duration.ofSeconds(2))
        Thread.sleep(100)

        assertTrue(store.writtenValues().none { it == "sk-a" || it == "sk-ab" })
    }

    private fun viewModel(gate: BiometricGate = FakeBiometricGate()) = SettingsViewModel(
        settingsRepository = settings,
        llmProviderFactory = dagger.Lazy { error("no provider calls in this test") },
        providerCredentialStore = store,
        biometricGate = gate
    )

    private fun pump(duration: Duration) {
        shadowOf(Looper.getMainLooper()).idleFor(duration)
    }

    private fun pumpUntil(what: String, condition: () -> Boolean) {
        repeat(100) {
            pump(Duration.ofMillis(100))
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out waiting for: $what; writes = ${store.writtenValues()}")
    }

    private class RecordingCredentialStore : ProviderCredentialStore {
        private val writes = CopyOnWriteArrayList<String>()

        fun writtenValues(): List<String> = writes.toList()

        override val recoveryState: StateFlow<ProviderCredentialRecoveryState> =
            MutableStateFlow(ProviderCredentialRecoveryState.Ready)

        override fun read(credential: ProviderCredentialId): CredentialStoreResult<String?> =
            CredentialStoreResult.Success(null)

        override fun readProviderApiKeys(): CredentialStoreResult<Map<String, String>> =
            CredentialStoreResult.Success(emptyMap())

        override fun write(credential: ProviderCredentialId, value: String): CredentialStoreResult<Unit> {
            writes.add(value)
            return CredentialStoreResult.Success(Unit)
        }

        override fun remove(credential: ProviderCredentialId): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)

        override fun migrateLegacyCredentials(): CredentialStoreResult<Unit> =
            CredentialStoreResult.Success(Unit)

        var resetCalls: Int = 0

        override fun resetForReentry(): CredentialStoreResult<Unit> {
            resetCalls++
            return CredentialStoreResult.Success(Unit)
        }
    }
}
