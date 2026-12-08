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
import androidx.compose.material.icons.sharp.AutoAwesome
import androidx.compose.material.icons.sharp.Bookmark
import androidx.compose.material.icons.sharp.Calculate
import androidx.compose.material.icons.sharp.ChevronRight
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.Dashboard
import androidx.compose.material.icons.sharp.Delete
import androidx.compose.material.icons.sharp.Description
import androidx.compose.material.icons.sharp.EditNote
import androidx.compose.material.icons.sharp.Home
import androidx.compose.material.icons.sharp.LibraryBooks
import androidx.compose.material.icons.sharp.MenuBook
import androidx.compose.material.icons.sharp.Search
import androidx.compose.material.icons.sharp.Settings
import androidx.compose.material.icons.sharp.Style
import androidx.compose.material.icons.sharp.Tune
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Sharp (clean/minimal).
 * Centralized so settings can switch icon style across the app.
 */
object AppIcons {
    fun home(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Home
        2 -> Icons.Filled.Home
        3 -> Icons.Sharp.Home
        else -> Icons.Rounded.Home
    }
    fun library(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.LibraryBooks
        2 -> Icons.Filled.LibraryBooks
        3 -> Icons.Sharp.LibraryBooks
        else -> Icons.Rounded.LibraryBooks
    }
    fun tools(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Calculate
        2 -> Icons.Filled.Calculate
        3 -> Icons.Sharp.Calculate
        else -> Icons.Rounded.Calculate
    }
    fun more(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Settings
        2 -> Icons.Filled.Settings
        3 -> Icons.Sharp.Dashboard
        else -> Icons.Rounded.Dashboard
    }
    fun search(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Search; else -> Icons.Rounded.Search }
    fun close(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Close; else -> Icons.Rounded.Close }
    fun bookmark(style: Int): ImageVector = when (style) {
        1 -> Icons.Outlined.Bookmark
        2 -> Icons.Filled.Bookmark
        3 -> Icons.Sharp.Bookmark
        else -> Icons.Rounded.Bookmark
    }
    fun notes(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.EditNote; else -> Icons.Rounded.EditNote }
    fun doc(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Description; else -> Icons.Rounded.Description }
    fun chevron(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.ChevronRight; else -> Icons.Rounded.ChevronRight }
    fun spark(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.AutoAwesome; else -> Icons.Rounded.AutoAwesome }
    fun delete(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Delete; else -> Icons.Rounded.Delete }
    fun tune(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Tune; else -> Icons.Rounded.Tune }
    fun expandMore(style: Int): ImageVector = Icons.Rounded.ExpandMore
    fun expandLess(style: Int): ImageVector = Icons.Rounded.ExpandLess
    fun cards(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.Style; else -> Icons.Rounded.Style }
    fun menuBook(style: Int): ImageVector = when (style) { 3 -> Icons.Sharp.MenuBook; else -> Icons.Rounded.MenuBook }
}
