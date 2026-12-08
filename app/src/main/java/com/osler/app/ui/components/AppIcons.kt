package com.osler.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.osler.app.ui.theme.LocalOsler
import compose.icons.Lucide
import compose.icons.lucide.BookOpen
import compose.icons.lucide.Bookmark
import compose.icons.lucide.Calculator
import compose.icons.lucide.ChevronRight
import compose.icons.lucide.FileText
import compose.icons.lucide.House
import compose.icons.lucide.LayoutGrid
import compose.icons.lucide.NotebookPen
import compose.icons.lucide.Search
import compose.icons.lucide.Settings
import compose.icons.lucide.Sparkles
import compose.icons.lucide.Trash2
import compose.icons.lucide.X

/**
 * 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Lucide.
 * Centralized so settings can switch icon style across the app.
 */
object AppIcons {
    fun home(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Home
        2 -> Icons.Filled.Home
        3 -> Lucide.House
        else -> Icons.Rounded.Home
    }
    fun library(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.LibraryBooks
        2 -> Icons.Filled.LibraryBooks
        3 -> Lucide.BookOpen
        else -> Icons.Rounded.LibraryBooks
    }
    fun tools(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Calculate
        2 -> Icons.Filled.Calculate
        3 -> Lucide.Calculator
        else -> Icons.Rounded.Calculate
    }
    fun more(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Settings
        2 -> Icons.Filled.Settings
        3 -> Lucide.Settings
        else -> Icons.Rounded.Dashboard
    }
    fun search(style: Int): ImageVector = when (style) {
        3 -> Lucide.Search
        else -> Icons.Rounded.Search
    }
    fun close(style: Int): ImageVector = when (style) {
        3 -> Lucide.X
        else -> Icons.Rounded.Close
    }
    fun bookmark(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Bookmark
        2 -> Icons.Filled.Bookmark
        3 -> Lucide.Bookmark
        else -> Icons.Rounded.Bookmark
    }
    fun notes(style: Int): ImageVector = when (style) {
        3 -> Lucide.NotebookPen
        else -> Icons.Rounded.EditNote
    }
    fun doc(style: Int): ImageVector = when (style) {
        3 -> Lucide.FileText
        else -> Icons.Rounded.Description
    }
    fun chevron(style: Int): ImageVector = when (style) {
        3 -> Lucide.ChevronRight
        else -> Icons.Rounded.ChevronRight
    }
    fun spark(style: Int): ImageVector = when (style) {
        3 -> Lucide.Sparkles
        else -> Icons.Rounded.AutoAwesome
    }
    fun delete(style: Int): ImageVector = when (style) {
        3 -> Lucide.Trash2
        else -> Icons.Rounded.Delete
    }
    fun tune(style: Int): ImageVector = when (style) {
        3 -> Lucide.LayoutGrid
        else -> Icons.Rounded.Tune
    }
    fun expandMore(style: Int): ImageVector = Icons.Rounded.ExpandMore
    fun expandLess(style: Int): ImageVector = Icons.Rounded.ExpandLess
    fun cards(style: Int): ImageVector = Icons.Rounded.Style
    fun menuBook(style: Int): ImageVector = when (style) { 3 -> Lucide.BookOpen; else -> Icons.Rounded.MenuBook }
}
