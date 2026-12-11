package com.opendroid.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.HelpOutline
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
fun HelpCenterScreen(
    onNavigateBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "HELP CENTER",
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
                        .border(1.dp, AccentCyan.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = CardBackground)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.HelpOutline,
                            contentDescription = "Help",
                            tint = AccentCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "How can we help?",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Quick answers to common questions",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            item {
                PolicySection(
                    title = "GETTING STARTED",
                    content = "1. Launch OpenDroid and complete the onboarding setup\n" +
                            "2. Enable the OpenDroid Accessibility Service in Android Settings\n" +
                            "3. Open Settings, confirm with your fingerprint, and enter your OpenRouter key\n" +
                            "4. Type a task, approve the plan, and approve each step\n\n" +
                            "Only Firefox is automated. Everything else is refused by the app's app list."
                )
            }

            item {
                PolicySection(
                    title = "HOW TASKS WORK",
                    content = "Type a request. The app plans a short task inside Firefox, shows you the plan, and asks before every step.\n\n" +
                            "Examples:\n\n" +
                            "• \"Search for today's weather in Firefox\"\n" +
                            "• \"Open the site and find the contact page\"\n" +
                            "• \"Save a note called shopping.txt with milk and eggs\"\n" +
                            "• \"Read shopping.txt back to me\"\n\n" +
                            "A fingerprint is required to start a task and to approve a plan. Refusing either runs nothing."
                )
            }

            item {
                PolicySection(
                    title = "SETTING UP API KEYS",
                    content = "OpenDroid sends requests through OpenRouter only, using the fixed model and providers shown in Settings.\n\n" +
                            "1. Confirm with your fingerprint\n" +
                            "2. Enter your OpenRouter API key\n" +
                            "3. Wait for the save (about one second after typing stops)\n\n" +
                            "The key is encrypted with Android Keystore. Changing or clearing it needs a fresh fingerprint."
                )
            }

            item {
                PolicySection(
                    title = "ACCESSIBILITY SERVICE",
                    content = "The Accessibility Service lets OpenDroid read and act on Firefox only.\n\n" +
                            "To enable it:\n" +
                            "1. Go to Android Settings → Accessibility\n" +
                            "2. Find \"OpenDroid\" in Installed Services\n" +
                            "3. Toggle it ON\n\n" +
                            "If any other app, the notification shade, a system dialog or an overlay is in front, the agent stops and reads nothing."
                )
            }

            item {
                PolicySection(
                    title = "AGENT FOLDER",
                    content = "The agent has one flat, private folder for plain-text files:\n\n" +
                            "• List the files and their sizes\n" +
                            "• Read one .txt or .md file (at most 64 KB)\n" +
                            "• Create a new file; it never overwrites, deletes or renames\n\n" +
                            "Page and file text that reaches the model is fenced as untrusted data and never stored in the plan or task history."
                )
            }

            item {
                PolicySection(
                    title = "MEMORY SYSTEM",
                    content = "OpenDroid has 4 types of memory:\n\n" +
                            "• Working Memory — Current session context (auto-cleared)\n" +
                            "• Episodic Memory — Conversation history\n" +
                            "• Semantic Memory — Facts about you (name, preferences)\n" +
                            "• Procedural Memory — Learned task patterns\n\n" +
                            "You can view and clear any memory type from the Memory tab."
                )
            }

            item {
                PolicySection(
                    title = "TROUBLESHOOTING",
                    content = "\"OpenDroid isn't responding\"\n" +
                            "→ Check that your OpenRouter key is valid and the phone has internet.\n\n" +
                            "\"The agent stops instead of acting\"\n" +
                            "→ Firefox must be the only app in front, with no dialog, shade or overlay showing.\n\n" +
                            "\"The fingerprint gate refuses everything\"\n" +
                            "→ If your fingerprints changed, the gate locks on purpose; clear the app's data to set it up again.\n\n" +
                            "\"App crashes on startup\"\n" +
                            "→ Clear app data and re-enter your settings. Your API keys are encrypted and will need to be re-entered."
                )
            }

            item {
                PolicySection(
                    title = "CONTACT & SUPPORT",
                    content = "• GitHub: github.com/NpcD3X/Opendroid\n" +
                            "• Security: report vulnerabilities privately through GitHub's security advisories on that repository, not in a public issue.\n\n" +
                            "OpenDroid is open source; contributions and bug reports are welcome."
                )
            }
        }
    }
}
