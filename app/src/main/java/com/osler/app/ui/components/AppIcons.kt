package com.osler.app.ui.components

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Thin wrappers kept for the dock. All icon styling (including Lucide) is resolved by [OslerIcons]
 * from the style chosen in Settings.
 */
object AppIcons {
    fun home(style: Int): ImageVector = OslerIcons.Rounded.Home
    fun library(style: Int): ImageVector = OslerIcons.Rounded.LibraryBooks
    fun menuBook(style: Int): ImageVector = OslerIcons.Rounded.MenuBook
    fun tools(style: Int): ImageVector = OslerIcons.Rounded.Calculate
    fun more(style: Int): ImageVector = OslerIcons.Rounded.MoreHoriz
    fun cards(style: Int): ImageVector = OslerIcons.Rounded.Style
    fun search(style: Int): ImageVector = OslerIcons.Rounded.Search
    fun close(style: Int): ImageVector = OslerIcons.Rounded.Close
    fun bookmark(style: Int): ImageVector = OslerIcons.Rounded.Bookmark
    fun notes(style: Int): ImageVector = OslerIcons.Rounded.EditNote
    fun doc(style: Int): ImageVector = OslerIcons.Rounded.Description
    fun chevron(style: Int): ImageVector = OslerIcons.Rounded.ChevronRight
    fun spark(style: Int): ImageVector = OslerIcons.Rounded.AutoAwesome
    fun delete(style: Int): ImageVector = OslerIcons.Rounded.Delete
    fun tune(style: Int): ImageVector = OslerIcons.Rounded.Tune
    fun expandMore(style: Int): ImageVector = OslerIcons.Rounded.ExpandMore
    fun expandLess(style: Int): ImageVector = OslerIcons.Rounded.ExpandLess
}
