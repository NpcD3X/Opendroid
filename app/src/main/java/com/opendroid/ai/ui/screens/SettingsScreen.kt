package com.opendroid.ai.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendroid.ai.core.llm.ConnectionTestState
import com.opendroid.ai.core.llm.OpenRouterPolicy
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.llm.error.LLMError
import com.opendroid.ai.core.security.ProviderCredentialRecoveryState
import com.opendroid.ai.ui.theme.AccentCyan
import com.opendroid.ai.ui.theme.BorderColor
import com.opendroid.ai.ui.theme.CardBackground
import com.opendroid.ai.ui.theme.DarkBackground
import com.opendroid.ai.ui.theme.TextPrimary
import com.opendroid.ai.ui.theme.TextSecondary
import com.opendroid.ai.ui.viewmodel.SettingsViewModel

/**
 * The only configurable things: the OpenRouter key and the theme. The model and the
 * providers are fixed in code and shown here read-only. Plan PR 7b rebuilds this screen
 * with a fingerprint gate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateToPrivacyPolicy: () -> Unit = {},
    onNavigateToTermsOfUse: () -> Unit = {},
    onNavigateToHelpCenter: () -> Unit = {},
    onNavigateToLicense: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
    onNavigateToPermissions: () -> Unit = {},
    onNavigateToCrashLog: () -> Unit = {},
    onNavigateToActionLog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val config by viewModel.llmConfig.collectAsState()
    val connectionResults by viewModel.connectionResults.collectAsState()
    val credentialRecovery by viewModel.providerCredentialRecoveryState.collectAsState()
    val gateMessage by viewModel.gateMessage.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val provider = ProviderCatalog.OPENROUTER

    androidx.compose.runtime.LaunchedEffect(gateMessage) {
        val message = gateMessage ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        viewModel.clearGateMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "SETTINGS",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        letterSpacing = 2.sp
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground,
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (credentialRecovery == ProviderCredentialRecoveryState.CredentialsMustBeReentered) {
                item {
                    SettingsCard(borderColor = Color(0xFFFF9800)) {
                        SectionLabel("KEY MUST BE RE-ENTERED", Color(0xFFFF9800))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "The saved key can't be read on this device, so a new key will not be saved. " +
                                "Clear the unavailable record, then enter your key again.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = viewModel::resetProviderCredentialsForReentry,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))
                        ) {
                            Text("Clear unavailable key", color = DarkBackground)
                        }
                    }
                }
            }

            item {
                SettingsCard {
                    SectionLabel("OPENROUTER KEY", AccentCyan)
                    Spacer(modifier = Modifier.height(12.dp))
                    SecureApiKeyField(
                        value = config.apiKeys[provider].orEmpty(),
                        onValueChange = { viewModel.updateApiKey(provider, it) },
                        label = "OpenRouter API key"
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { viewModel.testConnection(provider) },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                        ) {
                            Text("Test connection", color = DarkBackground)
                        }
                        Text(
                            text = connectionStatusLabel(connectionResults[provider]),
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            item {
                SettingsCard {
                    SectionLabel("MODEL AND PROVIDERS (FIXED)", TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = OpenRouterPolicy.MODEL, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    OpenRouterPolicy.PROVIDERS.forEach { p ->
                        Text(
                            text = "${p.displayName} (${p.region})" + if (p.isFallback) " - backup" else " - first choice",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Every request asks for zero data retention and denies data collection. " +
                            "A reply from any other provider is discarded. Regions are as listed by OpenRouter, not confirmed.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            item {
                SettingsCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Dark mode", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Switch(
                            checked = config.isDarkMode,
                            onCheckedChange = { viewModel.updateDarkMode(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = TextPrimary.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }

            item {
                SettingsCard {
                    SectionLabel("SAFETY (ALWAYS ON)", TextPrimary)
                    Text(
                        text = "Plan approval: ON. Every task is shown as a plan with every step and value. Your fingerprint approves exactly those steps, once. If the plan changes afterwards, nothing runs and you approve again. Typing yes does nothing. This cannot be turned off.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Text(
                        text = "Action log: ON. Times, action names and app names are kept on this phone for 30 days, never screen content. This cannot be turned off.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Text(
                        text = "Allowed app: Firefox only. Everything else is off limits and the agent cannot see it.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }

            item {
                SettingsCard {
                    SectionLabel("MORE", TextPrimary)
                    NavRow("Permissions", onNavigateToPermissions)
                    NavRow("Action log (view only)", onNavigateToActionLog)
                    NavRow("Crash logs", onNavigateToCrashLog)
                    NavRow("Privacy policy", onNavigateToPrivacyPolicy)
                    NavRow("Terms of use", onNavigateToTermsOfUse)
                    NavRow("Help center", onNavigateToHelpCenter)
                    NavRow("Licenses", onNavigateToLicense)
                    NavRow("About", onNavigateToAbout)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    borderColor: Color = BorderColor,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun SectionLabel(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        color = color
    )
}

@Composable
private fun NavRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 14.sp, color = TextPrimary)
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
    }
}

private fun connectionStatusLabel(state: ConnectionTestState?): String = when (state) {
    is ConnectionTestState.Testing -> "Testing\u2026"
    is ConnectionTestState.Connected ->
        "Connected with ${state.model} \u00B7 ${state.latencyMs} ms"
    is ConnectionTestState.Failed -> when (state.error) {
        LLMError.AuthInvalid -> "Key rejected"
        LLMError.AuthMissing -> "Key required"
        LLMError.QuotaExhausted -> "Quota exhausted"
        LLMError.RateLimited -> "Rate limited"
        LLMError.Network -> "Network error"
        else -> "Connection failed"
    }
    is ConnectionTestState.ConfigMissing -> when (state.reason) {
        LLMError.AuthMissing -> "Key required"
        else -> "Configuration required"
    }
    else -> "Not tested"
}

@Composable
private fun SecureApiKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (visible) "Hide API key" else "Show API key",
                    tint = TextSecondary
                )
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentCyan,
            unfocusedBorderColor = BorderColor,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = modifier.fillMaxWidth()
    )
}
