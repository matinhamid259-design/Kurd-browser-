package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.theme.BrowserIconStyle

object BrowserIcons {
    fun back(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.AutoMirrored.Rounded.ArrowBack
        BrowserIconStyle.OUTLINED -> Icons.AutoMirrored.Outlined.ArrowBack
        BrowserIconStyle.FILLED -> Icons.AutoMirrored.Filled.ArrowBack
    }

    fun forward(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.AutoMirrored.Rounded.ArrowForward
        BrowserIconStyle.OUTLINED -> Icons.AutoMirrored.Outlined.ArrowForward
        BrowserIconStyle.FILLED -> Icons.AutoMirrored.Filled.ArrowForward
    }

    fun home(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.Rounded.Home
        BrowserIconStyle.OUTLINED -> Icons.Outlined.Home
        BrowserIconStyle.FILLED -> Icons.Filled.Home
    }

    fun refresh(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.Rounded.Refresh
        BrowserIconStyle.OUTLINED -> Icons.Outlined.Refresh
        BrowserIconStyle.FILLED -> Icons.Filled.Refresh
    }

    fun bookmark(style: BrowserIconStyle, saved: Boolean): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder
        BrowserIconStyle.OUTLINED -> if (saved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder
        BrowserIconStyle.FILLED -> if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder
    }

    fun more(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.Rounded.MoreVert
        BrowserIconStyle.OUTLINED -> Icons.Outlined.MoreVert
        BrowserIconStyle.FILLED -> Icons.Filled.MoreVert
    }

    fun settings(style: BrowserIconStyle): ImageVector = when (style) {
        BrowserIconStyle.ROUNDED -> Icons.Rounded.Settings
        BrowserIconStyle.OUTLINED -> Icons.Outlined.Settings
        BrowserIconStyle.FILLED -> Icons.Filled.Settings
    }
}
