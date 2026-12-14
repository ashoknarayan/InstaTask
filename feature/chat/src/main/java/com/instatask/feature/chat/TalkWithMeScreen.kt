package com.instatask.feature.chat

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.instatask.core.database.ChatMessageEntity
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.worker.FeedOrdering
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

@HiltViewModel
class TalkViewModel @Inject constructor(
    app: Application,
    private val dao: InstaTaskDao,
) : AndroidViewModel(app) {
    val messages = dao.observeChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun send(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            dao.insertChatMessage(
                ChatMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    isFromUser = true,
                    text = text,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            FeedOrdering.enqueueBatch(WorkManager.getInstance(getApplication()))
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TalkWithMeScreen(
    onBack: () -> Unit,
    viewModel: TalkViewModel = hiltViewModel(),
) {
    var text by remember { mutableStateOf("") }
    var showPrompts by remember { mutableStateOf(true) }

    val messages by viewModel.messages.collectAsState()

    val prompts = listOf(
        "What are your upcoming tasks or deadlines?",
        "What are your long-term goals?",
        "What motivates you to achieve them?",
        "What are your peak energy times?"
    )

    // UI colors
    val backgroundColor = Color(0xFF100D16)
    val lavender = Color(0xFFCBAAFF)
    val userBubble = Color(0xFF56358C)
    val assistantBubble = Color(0xFF292333)
    val textColor = Color(0xFFF3EFF8)

    Scaffold(
        containerColor = backgroundColor,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Talk With Me",
                        color = textColor,
                        fontWeight = FontWeight.Medium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = lavender
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = backgroundColor
                )
            )
        }
    ) { padding ->

        val listState = rememberLazyListState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {

            // Onboarding prompts toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Onboarding prompts",
                    color = textColor,
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Skip prompts",
                        color = lavender,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(Modifier.width(8.dp))

                    Switch(
                        checked = !showPrompts,
                        onCheckedChange = {
                            showPrompts = !it
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = backgroundColor,
                            checkedTrackColor = lavender,
                            uncheckedThumbColor = lavender,
                            uncheckedTrackColor = assistantBubble
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Chat messages and suggestions
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

                // Existing chat messages
                items(
                    messages,
                    key = { it.messageId }
                ) { message ->

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            if (message.isFromUser)
                                Arrangement.End
                            else
                                Arrangement.Start
                    ) {
                        Surface(
                            modifier = Modifier.widthIn(max = 310.dp),
                            color = if (message.isFromUser)
                                userBubble
                            else
                                assistantBubble,
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text(
                                text = message.text,
                                color = textColor,
                                modifier = Modifier.padding(
                                    horizontal = 18.dp,
                                    vertical = 14.dp
                                ),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }

                // Onboarding suggestion prompts
                if (showPrompts) {
                    items(prompts) { prompt ->

                        OutlinedButton(
                            onClick = {
                                text = prompt
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(30.dp),
                            border = BorderStroke(
                                1.dp,
                                lavender.copy(alpha = 0.8f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = textColor
                            ),
                            contentPadding = PaddingValues(
                                horizontal = 18.dp,
                                vertical = 12.dp
                            )
                        ) {
                            Text(
                                text = prompt,
                                modifier = Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Message input field
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        "Add tasks, goals, constraints, or reflections...",
                        color = lavender.copy(alpha = 0.7f)
                    )
                },
                minLines = 3,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = lavender,
                    unfocusedBorderColor = Color(0xFF514660),
                    focusedTextColor = textColor,
                    unfocusedTextColor = textColor,
                    cursorColor = lavender
                )
            )

            Spacer(Modifier.height(18.dp))

            // Send to background planner
            Button(
                onClick = {
                    viewModel.send(text)
                    text = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = lavender,
                    contentColor = Color(0xFF28183D)
                )
            ) {
                Text(
                    "Send to background planner",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
