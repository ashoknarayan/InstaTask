package com.instatask.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

import com.instatask.feature.chat.TalkWithMeScreen
import com.instatask.feature.feed.FeedScreen
import com.instatask.feature.feed.PlanReviewScreen
import com.instatask.feature.feed.PlanReviewViewModel
import com.instatask.feature.tasks.TasksScreen
import com.instatask.feature.vault.VaultScreen

@Composable
fun InstaTaskNavHost() {

    val navController = rememberNavController()

    var targetTaskId by remember {
        mutableStateOf<String?>(null)
    }

    var targetPlanId by remember {
        mutableStateOf<String?>(null)
    }

    Box(Modifier.fillMaxSize()) {

        NavHost(
            navController = navController,
            startDestination = "feed"
        ) {

            // FEED SCREEN
            composable("feed") {
                FeedScreen(
                    onOpenTalkWithMe = {
                        navController.navigate("chat")
                    },

                    onOpenVault = {
                        navController.navigate("vault")
                    },

                    onOpenTasks = {
                        navController.navigate("tasks")
                    },

                    onOpenPlanReview = { planId ->
                        navController.navigate("planReview/$planId")
                    },

                    targetTaskId = targetTaskId,
                    targetPlanId = targetPlanId,

                    onTargetConsumed = {
                        targetTaskId = null
                        targetPlanId = null
                    }
                )
            }

            // CHAT SCREEN
            composable("chat") {
                TalkWithMeScreen(
                    onBack = {
                        navController.popBackStack()
                    }
                )
            }

            // VAULT SCREEN
            composable("vault") {
                VaultScreen(
                    onBack = {
                        navController.popBackStack()
                    }
                )
            }

            // TASKS SCREEN
            composable("tasks") {
                TasksScreen(
                    onBack = {
                        navController.popBackStack()
                    },

                    onOpenFeed = { taskId, planId ->
                        targetTaskId = taskId
                        targetPlanId = planId

                        navController.popBackStack(
                            route = "feed",
                            inclusive = false
                        )
                    },

                    onOpenPlanReview = { planId ->
                        navController.navigate("planReview/$planId")
                    }
                )
            }

            // PLAN REVIEW SCREEN
            composable(
                route = "planReview/{planId}",
                arguments = listOf(
                    navArgument("planId") {
                        type = NavType.StringType
                    }
                )
            ) { backStackEntry ->

                val planId = backStackEntry.arguments
                    ?.getString("planId")

                if (planId != null) {

                    val viewModel: PlanReviewViewModel = hiltViewModel()

                    PlanReviewScreen(
                        planId = planId,
                        viewModel = viewModel,

                        onApprove = {
                            navController.popBackStack()
                        },

                        onDiscard = {
                            navController.popBackStack()
                        }
                    )
                }
            }
        }
    }
}