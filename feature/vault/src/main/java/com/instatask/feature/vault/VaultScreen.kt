package com.instatask.feature.vault

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.instatask.core.database.InstaTaskDao
import com.instatask.core.database.ReelEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class VaultViewModel @Inject constructor(private val dao: InstaTaskDao) : ViewModel() {
    val starred = dao.observeStarredReels()
    val liked = dao.observeLikedReels()

    fun unstar(reel: ReelEntity) =
        viewModelScope.launch { dao.setReelStarred(reel.reelId, false, null) }

    fun unlike(reel: ReelEntity) =
        viewModelScope.launch { dao.setReelLiked(reel.reelId, false) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    onBack: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    var tab by remember { mutableIntStateOf(0) }
    val starred by viewModel.starred.collectAsState(initial = emptyList())
    val liked by viewModel.liked.collectAsState(initial = emptyList())
    val reels = if (tab == 0) starred else liked

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vault") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Starred") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Liked") })
            }
            if (reels.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = if (tab == 0) {
                                "You haven't starred anything"
                            } else {
                                "You haven't liked anything"
                            },
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            lineHeight = 34.sp
                        )

                        Text(
                            text = if (tab == 0) {
                                "When you star a post, it'll appear here."
                            } else {
                                "When you like a photo or video, it'll appear here."
                            },
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 26.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(reels, key = { it.reelId }) { reel ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            tonalElevation = 2.dp,
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(reel.markdownContent)
                                TextButton(
                                    onClick = {
                                        if (tab == 0) viewModel.unstar(reel)
                                        else viewModel.unlike(reel)
                                    },
                                ) {
                                    Text(if (tab == 0) "Remove from starred" else "Unlike")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
