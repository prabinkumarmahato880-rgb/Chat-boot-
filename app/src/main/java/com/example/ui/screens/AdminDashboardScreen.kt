package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.GeminiAiRepository
import com.example.model.AppConfig
import com.example.model.SystemLog
import com.example.model.UiState
import com.example.model.UserProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    appConfig: AppConfig,
    usersState: UiState<List<UserProfile>>,
    logsState: UiState<List<SystemLog>>,
    onBack: () -> Unit,
    onUpdateUser: (targetUid: String, status: String, plan: String, role: String) -> Unit,
    onSaveConfig: (AppConfig) -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "Users", "Features & AI", "Logs")

    var editableConfig by remember { mutableStateOf(appConfig) }
    LaunchedEffect(appConfig) {
        editableConfig = appConfig
    }

    val users = (usersState as? UiState.Success)?.data.orEmpty()
    val logs = (logsState as? UiState.Success)?.data.orEmpty()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxSize()
        ) {
            TopAppBar(
                title = { Text("Admin Control Center", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to profile")
                    }
                }
            )

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title, maxLines = 1) }
                    )
                }
            }

            when (selectedTab) {
                0 -> AdminOverviewTab(users = users, logs = logs, config = editableConfig)
                1 -> AdminUsersTab(usersState = usersState, onUpdateUser = onUpdateUser)
                2 -> AdminConfigTab(
                    config = editableConfig,
                    onConfigChange = { editableConfig = it },
                    onSave = { onSaveConfig(editableConfig) }
                )
                3 -> AdminLogsTab(logsState = logsState)
            }
        }
    }
}

@Composable
private fun AdminOverviewTab(
    users: List<UserProfile>,
    logs: List<SystemLog>,
    config: AppConfig
) {
    val activeCount = users.count { it.status == "active" }
    val blockedCount = users.count { it.status == "blocked" }
    val premiumCount = users.count { it.plan == "premium" }
    val totalDailyRequests = users.sumOf { it.dailyUsageCount }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard("Total Users", users.size.toString(), Modifier.weight(1f))
                KpiCard("Active", activeCount.toString(), Modifier.weight(1f))
                KpiCard("Blocked", blockedCount.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard("Premium Plans", premiumCount.toString(), Modifier.weight(1f))
                KpiCard("Requests Today", totalDailyRequests.toString(), Modifier.weight(1f))
                KpiCard("Logs/Feedback", logs.size.toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("System Status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Maintenance Mode: ${if (config.maintenanceMode) "ON" else "OFF"}")
                    Text("Default Chat Model: ${config.defaultChatModel}")
                    Text("Default Image Model: ${config.defaultImageModel}")
                    Text("Free Limit: ${config.freeDailyLimit}/day • Premium Limit: ${config.premiumDailyLimit}/day")
                }
            }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AdminUsersTab(
    usersState: UiState<List<UserProfile>>,
    onUpdateUser: (String, String, String, String) -> Unit
) {
    var query by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search users by name or email...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))

        when (usersState) {
            is UiState.Loading -> Text("Loading users...")
            is UiState.Error -> Text(usersState.message, color = MaterialTheme.colorScheme.error)
            is UiState.Success -> {
                val filtered = usersState.data.filter {
                    query.isBlank() ||
                        it.displayName.contains(query, ignoreCase = true) ||
                        it.email.contains(query, ignoreCase = true)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtered, key = { it.userId }) { user ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(user.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Plan: ${user.plan} • Status: ${user.status} • Today: ${user.dailyUsageCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = user.status == "blocked",
                                        onClick = {
                                            val nextStatus = if (user.status == "active") "blocked" else "active"
                                            onUpdateUser(user.userId, nextStatus, user.plan, user.role)
                                        },
                                        label = { Text(if (user.status == "active") "Block" else "Unblock") }
                                    )
                                    FilterChip(
                                        selected = user.plan == "premium",
                                        onClick = {
                                            val nextPlan = if (user.plan == "free") "premium" else "free"
                                            onUpdateUser(user.userId, user.status, nextPlan, user.role)
                                        },
                                        label = { Text(if (user.plan == "free") "Grant Premium" else "Set Free") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminConfigTab(
    config: AppConfig,
    onConfigChange: (AppConfig) -> Unit,
    onSave: () -> Unit
) {
    var freeLimitInput by remember(config.freeDailyLimit) { mutableStateOf(config.freeDailyLimit.toString()) }
    var premiumLimitInput by remember(config.premiumDailyLimit) { mutableStateOf(config.premiumDailyLimit.toString()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Feature Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleRow("Maintenance Mode", config.maintenanceMode) {
                        onConfigChange(config.copy(maintenanceMode = it))
                    }
                    ToggleRow("AI Text Chat", config.chatEnabled) {
                        onConfigChange(config.copy(chatEnabled = it))
                    }
                    ToggleRow("Live Voice Chat", config.voiceEnabled) {
                        onConfigChange(config.copy(voiceEnabled = it))
                    }
                    ToggleRow("Image Studio", config.imageGenEnabled) {
                        onConfigChange(config.copy(imageGenEnabled = it))
                    }
                    ToggleRow("Mathematics Solver", config.mathSolverEnabled) {
                        onConfigChange(config.copy(mathSolverEnabled = it))
                    }
                    ToggleRow("Google Search Grounding", config.searchGroundingEnabled) {
                        onConfigChange(config.copy(searchGroundingEnabled = it))
                    }
                    ToggleRow("High Thinking Mode", config.highThinkingEnabled) {
                        onConfigChange(config.copy(highThinkingEnabled = it))
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("AI Models & Usage Limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            GeminiAiRepository.MODEL_CHAT_SEARCH,
                            GeminiAiRepository.MODEL_FAST,
                            GeminiAiRepository.MODEL_VISION
                        ).forEach { model ->
                            FilterChip(
                                selected = config.defaultChatModel == model,
                                onClick = { onConfigChange(config.copy(defaultChatModel = model)) },
                                label = { Text(model.removePrefix("gemini-")) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = freeLimitInput,
                            onValueChange = {
                                freeLimitInput = it
                                it.toLongOrNull()?.let { n -> onConfigChange(config.copy(freeDailyLimit = n)) }
                            },
                            label = { Text("Free Daily Limit") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = premiumLimitInput,
                            onValueChange = {
                                premiumLimitInput = it
                                it.toLongOrNull()?.let { n -> onConfigChange(config.copy(premiumDailyLimit = n)) }
                            },
                            label = { Text("Premium Daily Limit") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Announcements & Notifications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    ToggleRow("Show Announcement Banner", config.announcementActive) {
                        onConfigChange(config.copy(announcementActive = it))
                    }
                    OutlinedTextField(
                        value = config.announcementTitle,
                        onValueChange = { onConfigChange(config.copy(announcementTitle = it)) },
                        label = { Text("Banner Title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = config.announcementBody,
                        onValueChange = { onConfigChange(config.copy(announcementBody = it)) },
                        label = { Text("Banner Message") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            }
        }

        item {
            Button(
                onClick = onSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("admin_save_config_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Save & Publish Configuration", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AdminLogsTab(logsState: UiState<List<SystemLog>>) {
    when (logsState) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading logs...") }
        is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp)) { Text(logsState.message, color = MaterialTheme.colorScheme.error) }
        is UiState.Success -> {
            val list = logsState.data
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No error logs or feedback recorded yet.")
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { log ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = log.category.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (log.category == "feedback") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                    if (log.rating > 0) {
                                        Text("${log.rating}/5 ★", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(log.message, style = MaterialTheme.typography.bodyMedium)
                                if (!log.screen.isNullOrBlank()) {
                                    Text(
                                        text = "Screen: ${log.screen}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
