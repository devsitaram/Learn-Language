package com.learn.deutsch.utils.wrapper

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.learn.deutsch.R
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.AppSnackbarShower
import com.learn.deutsch.utils.components.LocalAppSnackbar
import com.learn.deutsch.utils.components.LocalFullScreenContent
import com.learn.deutsch.utils.components.SnackbarTone

/**
 * Height of a bottom navigation bar inside the current screen (the Dashboard's), so snack bars
 * appear above it instead of over it. 0 for screens without one.
 */
val LocalBottomBarHeight = staticCompositionLocalOf { mutableStateOf(0.dp) }

/**
 * The app-wide wrapper (set in MainActivity around the NavHost), so every screen gets the same:
 * - [LocalAppSnackbar] (one queue),
 * - the primary strips behind the status bar and the system navigation bar,
 * - keyboard spacing and tap-outside-to-hide-the-keyboard,
 * - the offline badge and the "no internet" snack bar.
 */
@Composable
fun AppWrapper(content: @Composable () -> Unit) {
    val hostState = remember { SnackbarHostState() }
    val showSnackbar = remember(hostState) {
        AppSnackbarShower { msg ->
            hostState.currentSnackbarData?.dismiss()
            val result = hostState.showSnackbar(
                AppSnackbarVisuals(
                    message = msg.text,
                    actionLabel = msg.actionLabel,
                    withDismissAction = msg.actionLabel == null && msg.tone == SnackbarTone.ERROR,
                    duration = msg.duration,
                    tone = msg.tone,
                )
            )
            if (result == SnackbarResult.ActionPerformed) msg.onAction?.invoke()
        }
    }
    // Losing the connection: a short snack bar once, then the badge stays.
    val online = rememberIsOnline()
    val noInternet = stringResource(R.string.status_no_internet)
    LaunchedEffect(online) { if (!online) showSnackbar.show(AppSnackbarMessage(noInternet, SnackbarTone.ERROR)) }

    val fullScreen by LocalFullScreenContent.current
    val bottomBar = remember { mutableStateOf(0.dp) }
    val isImeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme

    CompositionLocalProvider(
        LocalAppSnackbar provides showSnackbar,
        LocalBottomBarHeight provides bottomBar,
    ) {
        Column(Modifier.fillMaxSize()) {
            // On Android 15+ this strip is the only way to color the status bar (edge-to-edge).
            Box(Modifier.fillMaxWidth().background(colors.primary).windowInsetsTopHeight(WindowInsets.statusBars))
            Box(
                Modifier
                    .weight(1f)
                    // Without the keyboard the bottom strip handles the navigation bar inset.
                    .consumeWindowInsets(if (!isImeVisible) WindowInsets.navigationBars else WindowInsets(0, 0, 0, 0))
                    .imePadding()
                    // A tap that nothing else handles clears focus, which hides the keyboard.
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
            ) {
                content()
                // Top-right, level with each screen's title; not over a full-window screen's title.
                if (!online && !fullScreen) NetworkStatus(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp))
                AppSnackbarHost(
                    hostState,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomBar.value)
                        .padding(8.dp)
                        .testTag("app_snackbar"),
                )
            }
            // Primary-colored strip behind the system gesture / 3-button navigation area; hidden
            // with the keyboard so it adds no gap above it.
            if (!isImeVisible) {
                Box(Modifier.fillMaxWidth().background(colors.primary).windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val tone = (data.visuals as? AppSnackbarVisuals)?.tone ?: SnackbarTone.INFO
        val [container, content, actionColor] = when (tone) {
            SnackbarTone.ERROR -> Triple(colors.errorContainer, colors.onErrorContainer, colors.error)
            SnackbarTone.SUCCESS -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
            SnackbarTone.INFO -> Triple(colors.inverseSurface, colors.inverseOnSurface, colors.inversePrimary)
        }
        Snackbar(
            snackbarData = data,
            containerColor = container,
            contentColor = content,
            actionColor = actionColor,
            dismissActionContentColor = content,
        )
    }
}

class AppSnackbarVisuals(
    override val message: String,
    override val actionLabel: String?,
    override val withDismissAction: Boolean,
    override val duration: SnackbarDuration,
    val tone: SnackbarTone,
) : SnackbarVisuals
