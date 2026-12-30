package com.instatask.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.instatask.feature.chat.TalkWithMeScreen
import com.instatask.feature.feed.FeedScreen
import com.instatask.feature.tasks.TasksScreen
import com.instatask.feature.vault.VaultScreen

@Composable
fun InstaTaskNavHost() {
    val navController = rememberNavController()
    var targetTaskId by remember { mutableStateOf<String?>(null) }
    var targetPlanId by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = "feed") {
            composable("feed") {
                FeedScreen(
                    onOpenTalkWithMe = { navController.navigate("chat") },
                    onOpenVault = { navController.navigate("vault") },
                    onOpenTasks = { navController.navigate("tasks") },
                    targetTaskId = targetTaskId,
                    targetPlanId = targetPlanId,
                    onTargetConsumed = {
                        targetTaskId = null
                        targetPlanId = null
                    },
                )
            }
            composable("chat") {
                TalkWithMeScreen(onBack = { navController.popBackStack() })
            }
            composable("vault") {
                VaultScreen(onBack = { navController.popBackStack() })
            }
            composable("tasks") {
                TasksScreen(
                    onBack = { navController.popBackStack() },
                    onOpenFeed = { taskId, planId ->
                        targetTaskId = taskId
                        targetPlanId = planId
                        navController.popBackStack(route = "feed", inclusive = false)
                    },
                )
            }
        }
    }
}
