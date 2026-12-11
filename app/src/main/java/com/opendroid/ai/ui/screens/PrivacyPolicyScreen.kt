package com.opendroid.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendroid.ai.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyScreen(
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "PRIVACY POLICY",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        letterSpacing = 2.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Header card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Privacy",
                            tint = AccentCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Your Privacy Matters",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Last updated: August 2026",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Section: Overview
            item {
                PolicySection(
                    title = "1. OVERVIEW",
                    content = "OpenDroid is an autonomous AI assistant that runs entirely on your Android device. " +
                            "We are committed to protecting your privacy and ensuring transparency about how your data is handled. " +
                            "This policy explains what data OpenDroid collects, how it is used, and your rights regarding that data."
                )
            }

            // Section: Data Collection
            item {
                PolicySection(
                    title = "2. DATA COLLECTION",
                    content = "OpenDroid processes the following data locally on your device:\n\n" +
                            "• The text requests you type\n" +
                            "• Conversation history for context-aware replies\n" +
                            "• Plain-text files you ask the agent to keep in its own folder\n" +
                            "• The local action log (last 30 days, no screen or file text)\n\n" +
                            "All data is stored on the device. No data is collected by the OpenDroid developers."
                )
            }

            // Section: LLM Providers
            item {
                PolicySection(
                    title = "3. THIRD-PARTY LLM PROVIDERS",
                    content = "OpenDroid sends requests through OpenRouter only, using the model and providers pinned in the app, " +
                            "with zero data retention requested. OpenRouter and its upstream providers have their own privacy policies.\n\n" +
                            "• Your OpenRouter key is stored locally, encrypted with Android Keystore, and never sent to OpenDroid servers.\n" +
                            "• Page and file text sent to the model is fenced as untrusted data and is not stored in the plan or task history."
                )
            }

            // Section: Permissions
            item {
                PolicySection(
                    title = "4. DEVICE PERMISSIONS",
                    content = "OpenDroid requests only what it uses:\n\n" +
                            "• Internet and network state — to reach OpenRouter\n" +
                            "• Accessibility Service — to read and act inside Firefox only\n" +
                            "• Notifications and foreground service — to show that a task is running\n" +
                            "• Biometric — for the fingerprint gate\n\n" +
                            "There is no microphone, camera, contacts, SMS, telephony, calendar, location, storage, usage-stats, write-settings or all-packages permission."
                )
            }

            // Section: Accessibility Service Declaration
            item {
                PolicySection(
                    title = "4b. ACCESSIBILITY SERVICE",
                    content = "OpenDroid uses Android Accessibility Service to read and act inside Firefox when you explicitly request it.\n\n" +
                            "The Accessibility Service:\n\n" +
                            "• Only activates when you enable it in Android Settings\n" +
                            "• Only acts when you give OpenDroid a command\n" +
                            "• Does NOT run in the background without your command\n" +
                            "• Does NOT read passwords or banking information\n" +
                            "• Does NOT record or log screen content passively\n" +
                            "• Does NOT collect, store, or transmit any data observed through the Accessibility Service to external servers\n\n" +
                            "The service is used solely to perform on-screen actions you request, such as tapping buttons or typing text in other apps. " +
                            "You can revoke Accessibility Service access at any time from Android Settings > Accessibility > OpenDroid."
                )
            }

            // Section: Data Storage
            item {
                PolicySection(
                    title = "5. DATA STORAGE & RETENTION",
                    content = "• All conversation history, memory facts, and task logs are stored in a local SQLite database on your device.\n" +
                            "• Memory entries support time-to-live (TTL) and are automatically cleaned on expiration.\n" +
                            "• Execution history remains until you clear it from System Logs or uninstall the app.\n" +
                            "• You can clear any memory type (Working, Episodic, Semantic, Procedural) from the Memory screen.\n" +
                            "• Uninstalling the app removes all stored data permanently."
                )
            }

            // Section: Data Sharing
            item {
                PolicySection(
                    title = "6. DATA SHARING",
                    content = "OpenDroid does NOT:\n\n" +
                            "• Sell, rent, or share your personal data with third parties\n" +
                            "• Collect analytics, telemetry, or usage statistics\n" +
                            "• Transmit data to any server owned by the OpenDroid team\n" +
                            "• Display advertisements or use ad-tracking technologies\n\n" +
                            "The only external data transmission occurs when your queries are sent to the LLM provider you have configured."
                )
            }

            // Section: Security
            item {
                PolicySection(
                    title = "7. SECURITY",
                    content = "• API keys are stored with Android Keystore AES-256-GCM encryption on your device.\n" +
                            "• Your profile name and birth date are encrypted the same way, with a separate device key.\n" +
                            "• Encryption keys never leave the device's hardware-backed keystore, so encrypted values cannot be read on another device or restored from a backup.\n" +
                            "• If a key is invalidated, the affected values are not recoverable and are never rewritten unencrypted; the app asks you to enter them again.\n" +
                            "• Ordinary non-personal settings, such as whether onboarding is complete, are stored unencrypted in app-private storage.\n" +
                            "• All LLM API communication uses HTTPS encryption.\n" +
                            "• The accessibility service only activates when explicitly enabled by you.\n" +
                            "• Destructive actions (device restart, file deletion) require user confirmation."
                )
            }

            // Section: Children
            item {
                PolicySection(
                    title = "8. CHILDREN'S PRIVACY",
                    content = "OpenDroid is not intended for use by children under 13 years of age. " +
                            "We do not knowingly collect information from children."
                )
            }

            // Section: Changes
            item {
                PolicySection(
                    title = "9. CHANGES TO THIS POLICY",
                    content = "We may update this privacy policy from time to time. Any changes will be reflected in the app with an updated \"Last updated\" date. " +
                            "Continued use of OpenDroid after changes constitutes acceptance of the updated policy."
                )
            }

            // Section: Contact
            item {
                PolicySection(
                    title = "10. CONTACT",
                    content = "If you have questions about this privacy policy or OpenDroid's data practices, " +
                            "please open an issue on the GitHub repository (NpcD3X/Opendroid)."
                )
            }
        }
    }
}

@Composable
internal fun PolicySection(
    title: String,
    content: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = AccentCyan
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = content,
                fontSize = 13.sp,
                color = TextPrimary,
                lineHeight = 20.sp
            )
        }
    }
}
