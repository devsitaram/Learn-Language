package com.learn.deutsch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * App theme. [darkTheme] defaults to the system setting; MainActivity passes the user's choice
 * from Settings (System / Light / Dark) instead.
 *
 * Dynamic (wallpaper-based) colour is deliberately not used: the fixed palette keeps the
 * language cards, banners and chips consistent and readable on every device.
 *
 * The status bar is not coloured here: on Android 15+ (this app targets SDK 37) the bar is always
 * transparent and window.statusBarColor is ignored. MainActivity paints the primary-coloured
 * strip behind it and sets the matching icon colour instead.
 */
@Composable
fun LernDeutschTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
