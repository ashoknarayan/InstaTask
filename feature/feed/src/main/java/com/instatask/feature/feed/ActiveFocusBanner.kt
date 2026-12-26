package com.instatask.feature.feed

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.instatask.core.model.ActiveStopwatchState
import com.instatask.core.model.StopwatchRunState
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

@Composable
fun ActiveFocusBanner(
    state: ActiveStopwatchState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = { SystemClock.elapsedRealtime() },
) {
    if (state.runState == StopwatchRunState.IDLE) return

    var currentTimeMs by remember(state.sessionId, state.runState) {
        mutableLongStateOf(nowProvider())
    }

    LaunchedEffect(state.sessionId, state.runState) {
        while (state.runState == StopwatchRunState.RUNNING) {
            currentTimeMs = nowProvider()
            delay(1.seconds)
        }
    }

    val elapsedMs = state.computeCurrentElapsedMs(currentTimeMs)
    val timeText = formatElapsedTime(elapsedMs)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF26344D),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Focus session: ${state.taskTitle}",
                color = Color.White,
            )

            Text(
                text = timeText,
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.runState == StopwatchRunState.RUNNING) {
                    Button(onClick = onPause) {
                        Text("Pause")
                    }
                } else {
                    Button(onClick = onResume) {
                        Text("Resume")
                    }
                }

                Button(onClick = onStop) {
                    Text("Stop")
                }
            }
        }
    }
}

private fun formatElapsedTime(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d:%02d".format(hours, minutes, seconds)
}