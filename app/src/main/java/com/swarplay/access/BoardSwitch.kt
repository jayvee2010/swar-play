package com.swarplay.access

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.swarplay.core.GameAction
import com.swarplay.core.SessionController.State
import kotlinx.coroutines.delay

/** The local board has synchronous moves and does not need the Android gesture waiting page. */
enum class BoardChoice(val label: String, val move: GameAction? = null) {
    LEFT("Left",GameAction.LEFT), UP("Up",GameAction.UP), RIGHT("Right",GameAction.RIGHT),
    DOWN("Down",GameAction.DOWN), SKIP("Play this move"), END("End practice"),
    PAUSE("Pause"), RESUME("Resume"), STOP("Stop");

    companion object {
        fun available(state: State): List<BoardChoice> = when (state) {
            State.READY -> listOf(LEFT,UP,RIGHT,DOWN,PAUSE,END,STOP)
            State.FREE_PLAY -> listOf(LEFT,UP,RIGHT,DOWN,PAUSE,STOP)
            State.AWAITING_CUE -> listOf(SKIP,PAUSE,END,STOP)
            State.PAUSED -> listOf(RESUME,STOP)
            State.RESTING -> listOf(PAUSE,STOP)
            State.STOPPED -> emptyList()
        }
    }
}

/** Only the press target captured on this page can be selected at release. */
@Composable
fun BoardSwitch(state: State, interval: Long, select: (BoardChoice) -> Unit) {
    val choices = BoardChoice.available(state)
    if (interval == 0L || choices.isEmpty()) return
    val latest by rememberUpdatedState(select)
    var index by remember(state) { mutableIntStateOf(0) }
    var held by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state,interval,held) {
        while (!held) {
            delay(interval)
            index = (index + 1) % choices.size
        }
    }
    Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .semantics {
                role = Role.Button
                onClick { latest(choices[index]); true }
            }
            .pointerInput(state,interval) {
                detectTapGestures(onPress = {
                    val latched = choices[index]
                    held = true
                    try { if (tryAwaitRelease()) latest(latched) } finally { held = false }
                })
            }) {
        Text("Select   ›   ${choices[index].label}", Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleLarge)
    }
}
