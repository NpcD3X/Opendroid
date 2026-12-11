package com.opendroid.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opendroid.ai.core.llm.ConnectionTestPlanner
import com.opendroid.ai.core.llm.ConnectionTestState
import com.opendroid.ai.core.llm.LLMRequest
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.llm.ResponseFormat
import com.opendroid.ai.core.llm.RetryPolicy
import com.opendroid.ai.core.llm.error.SecretRegistry
import com.opendroid.ai.core.security.CredentialStoreResult
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.core.security.ProviderCredentialStore
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.models.LLMConfig
import com.opendroid.ai.data.models.selectedModelFor
import com.opendroid.ai.data.repository.SettingsRepository
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

/** Settings state: the OpenRouter key, the connection test and the theme. Nothing else is configurable here. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    val settingsRepository: SettingsRepository,
    private val llmProviderFactory: Lazy<com.opendroid.ai.core.llm.LLMProviderFactory>,
    private val providerCredentialStore: ProviderCredentialStore,
    private val biometricGate: com.opendroid.ai.core.security.BiometricGate
) : ViewModel() {

    private val _llmConfig = MutableStateFlow(LLMConfig())
    val llmConfig: StateFlow<LLMConfig> = _llmConfig

    private val configSaver = OptimisticConfigSaver(
        uiConfig = _llmConfig,
        persist = { update -> settingsRepository.updateConfig(update) },
        readStored = { settingsRepository.llmConfig.first() }
    )

    private val _connectionResults =
        MutableStateFlow<Map<String, ConnectionTestState>>(emptyMap())
    val connectionResults: StateFlow<Map<String, ConnectionTestState>> = _connectionResults.asStateFlow()

    private val _connectionBatchProgress = MutableStateFlow<ConnectionTestState.Testing?>(null)
    val connectionBatchProgress: StateFlow<ConnectionTestState.Testing?> =
        _connectionBatchProgress.asStateFlow()

    private var connectionTestJob: Job? = null
    private val apiKeyUpdateJobs = mutableMapOf<String, Job>()

    private var isLoaded = false

    val providerCredentialRecoveryState = providerCredentialStore.recoveryState
    val providerCredentialPersistenceState = settingsRepository.providerCredentialPersistenceState

    private val _gateMessage = MutableStateFlow<String?>(null)
    /** A plain-words refusal from the fingerprint gate, for the screen or a toast. */
    val gateMessage: StateFlow<String?> = _gateMessage.asStateFlow()

    fun clearGateMessage() {
        _gateMessage.value = null
    }

    /** Gates the Settings tab itself, on every entry. */
    fun authorizeSettingsEntry(onAllowed: () -> Unit, onDenied: (String) -> Unit) {
        viewModelScope.launch {
            when (val result = biometricGate.authorize("Open Settings")) {
                com.opendroid.ai.core.security.GateResult.Allowed ->
                    withContext(Dispatchers.Main.immediate) { onAllowed() }
                is com.opendroid.ai.core.security.GateResult.Denied ->
                    withContext(Dispatchers.Main.immediate) {
                        _gateMessage.value = result.message
                        onDenied(result.message)
                    }
            }
        }
    }

    private suspend fun authorized(reason: String): Boolean =
        when (val result = biometricGate.authorize(reason)) {
            com.opendroid.ai.core.security.GateResult.Allowed -> true
            is com.opendroid.ai.core.security.GateResult.Denied -> {
                _gateMessage.value = result.message
                false
            }
        }

    private suspend fun revertApiKey(providerName: String) {
        val stored = settingsRepository.llmConfig.first().apiKeys
        _llmConfig.value = _llmConfig.value.copy(
            apiKeys = _llmConfig.value.apiKeys.withEntryFrom(stored, providerName)
        )
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            providerCredentialStore.migrateLegacyCredentials()
        }
        viewModelScope.launch {
            settingsRepository.llmConfig.collect { config ->
                if (!isLoaded) {
                    _llmConfig.value = config
                    isLoaded = true
                } else {
                    // The key being typed is held in memory until its debounced save lands.
                    _llmConfig.value = config.copy(apiKeys = _llmConfig.value.apiKeys)
                }
            }
        }
        viewModelScope.launch {
            providerCredentialStore.recoveryState.collect { state ->
                if (state == ProviderCredentialRecoveryState.CredentialsMustBeReentered) {
                    // An already hydrated in-memory snapshot must not become a credential
                    // fallback after direct-store recovery begins.
                    _llmConfig.value = _llmConfig.value.copy(apiKeys = emptyMap())
                }
            }
        }
    }

    /** Removes only unavailable provider credential records so the user can enter new values. */
    fun resetProviderCredentialsForReentry() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!authorized("Clear the saved provider key")) return@launch
            if (settingsRepository.resetProviderCredentialsForReentry() is CredentialStoreResult.Success) {
                withContext(Dispatchers.Main.immediate) {
                    _llmConfig.value = _llmConfig.value.copy(apiKeys = emptyMap())
                }
            }
        }
    }

    fun updateApiKey(providerName: String, key: String) {
        val keys = _llmConfig.value.apiKeys.toMutableMap()
        keys[providerName] = key
        _llmConfig.value = _llmConfig.value.copy(apiKeys = keys)

        apiKeyUpdateJobs[providerName]?.cancel()
        apiKeyUpdateJobs[providerName] = viewModelScope.launch {
            try {
                delay(1000)
                if (!authorized("Change the saved API key")) {
                    revertApiKey(providerName)
                    return@launch
                }
                configSaver.save(
                    revert = { stored -> copy(apiKeys = apiKeys.withEntryFrom(stored.apiKeys, providerName)) }
                ) { current ->
                    val currentKeys = current.apiKeys.toMutableMap()
                    currentKeys[providerName] = key
                    current.copy(apiKeys = currentKeys)
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    android.util.Log.e("SettingsViewModel", "Failed to update API Key", e)
                }
            }
        }
    }

    fun testConnection(providerName: String) {
        connectionTestJob?.cancel()
        clearInFlightConnectionState()
        connectionTestJob = viewModelScope.launch {
            if (!authorized("Test the connection")) return@launch
            runConnectionTest(providerName, index = 1, total = 1)
        }
    }

    fun testAllConfigured() {
        connectionTestJob?.cancel()
        clearInFlightConnectionState()
        connectionTestJob = viewModelScope.launch {
            if (!authorized("Test the connection")) return@launch
            val snapshot = _llmConfig.value
            val providers = ConnectionTestPlanner.configuredProviders(snapshot)
            providers.forEachIndexed { index, providerName ->
                if (!coroutineContext.isActive) return@launch
                _connectionBatchProgress.value = ConnectionTestState.Testing(
                    provider = providerName,
                    index = index + 1,
                    total = providers.size
                )
                runConnectionTest(providerName, index = index + 1, total = providers.size)
            }
            _connectionBatchProgress.value = null
        }
    }

    fun cancelConnectionTests() {
        connectionTestJob?.cancel()
        connectionTestJob = null
        clearInFlightConnectionState()
    }

    /**
     * Resets everything a cancelled test run would otherwise leave dangling: the batch
     * progress banner and any provider row still stuck at Testing.
     */
    private fun clearInFlightConnectionState() {
        _connectionBatchProgress.value = null
        val results = _connectionResults.value
        if (results.values.any { it is ConnectionTestState.Testing }) {
            _connectionResults.value = results.filterValues { it !is ConnectionTestState.Testing }
        }
    }

    private suspend fun runConnectionTest(providerName: String, index: Int, total: Int) {
        val provider = ProviderCatalog.canonicalName(providerName)
        val snapshot = _llmConfig.value
        val model = snapshot.selectedModelFor(provider)
        val now = System.currentTimeMillis()
        val gap = ConnectionTestPlanner.configurationGap(snapshot, provider)
        if (gap != null) {
            publishConnectionResult(ConnectionTestPlanner.stamp(gap, now))
            return
        }

        publishConnectionResult(ConnectionTestState.Testing(provider, index, total))
        val candidateKey = snapshot.apiKeys[provider].orEmpty()
        val registrations = buildList {
            if (candidateKey.isNotBlank()) add(SecretRegistry.register(candidateKey))
        }
        try {
            // Flush the on-screen key first: the provider reads the saved config, which lags
            // typing by the save debounce.
            settingsRepository.updateConfig { current ->
                ConnectionTestPlanner.withCandidateConnection(current, snapshot, provider)
            }
            val factory = llmProviderFactory.get()
            val llmProvider = factory.getProviderByName(provider)
            val request = LLMRequest(
                systemPrompt = com.opendroid.ai.core.llm.prompts.AgentPrompts.PING_SYSTEM_PROMPT,
                messages = listOf(
                    ChatMessage(id = "1", text = "ping", sender = ChatMessage.Sender.USER)
                ),
                responseFormat = ResponseFormat.TEXT,
                retryPolicy = RetryPolicy.NONE
            )
            val response = llmProvider.complete(request)
            val connected = ConnectionTestPlanner.success(
                provider = provider,
                model = response.model.ifBlank { model },
                latencyMs = response.latencyMs,
                testedAtMillis = System.currentTimeMillis()
            )
            publishConnectionResult(connected)
            val updatedBenchmarks = _llmConfig.value.latencyBenchmarks.toMutableMap()
            updatedBenchmarks[provider] = connected.latencyMs
            _llmConfig.value = _llmConfig.value.copy(latencyBenchmarks = updatedBenchmarks)
            configSaver.save(
                revert = { stored ->
                    copy(latencyBenchmarks = latencyBenchmarks.withEntryFrom(stored.latencyBenchmarks, provider))
                }
            ) { current ->
                current.copy(
                    latencyBenchmarks = current.latencyBenchmarks + (provider to connected.latencyMs)
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            publishConnectionResult(
                ConnectionTestPlanner.fromException(
                    provider = provider,
                    model = model,
                    throwable = e,
                    testedAtMillis = System.currentTimeMillis()
                )
            )
        } finally {
            registrations.asReversed().forEach(AutoCloseable::close)
        }
    }

    private fun publishConnectionResult(state: ConnectionTestState) {
        val provider = when (state) {
            is ConnectionTestState.Idle -> return
            is ConnectionTestState.Testing -> state.provider
            is ConnectionTestState.Connected -> state.provider
            is ConnectionTestState.Failed -> state.provider
            is ConnectionTestState.ConfigMissing -> state.provider
        }
        _connectionResults.value = _connectionResults.value + (provider to state)
    }

    fun updateDarkMode(enabled: Boolean) {
        _llmConfig.value = _llmConfig.value.copy(isDarkMode = enabled)
        viewModelScope.launch {
            configSaver.save(
                revert = { stored -> copy(isDarkMode = stored.isDarkMode) }
            ) { current ->
                current.copy(isDarkMode = enabled)
            }
        }
    }
}
