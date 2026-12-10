package com.opendroid.ai.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opendroid.ai.ui.viewmodel.ActionLogViewModel

/**
 * Everything the agent did, newest first. View only: no delete, no edit, no export. It shows
 * times, action names, app packages and outcomes, never screen content or typed text.
 * Entries older than 30 days are removed automatically when this screen opens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionLogScreen(viewModel: ActionLogViewModel, onBack: () -> Unit) {
    val entries = remember { viewModel.load() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Action log") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Text(
                "View only. Kept on this phone for 30 days. No screen content or typed text is stored.",
                fontSize = 12.sp
            )
            if (entries.isEmpty()) {
                Text("Nothing recorded yet.", modifier = Modifier.padding(top = 16.dp))
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                    items(entries) { e ->
                        val extra = if (e.detail.isBlank()) "" else " (${e.detail})"
                        Text(
                            "${e.time}  ${e.action}  ${e.packageName}  ${e.outcome}$extra",
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
