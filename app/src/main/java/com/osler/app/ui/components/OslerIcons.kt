package com.osler.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.sharp.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.osler.app.ui.icons.LArchive
import com.osler.app.ui.icons.LArrowLeft
import com.osler.app.ui.icons.LBookmark
import com.osler.app.ui.icons.LBookmarkBorder
import com.osler.app.ui.icons.LBookmarkCheck
import com.osler.app.ui.icons.LBookOpen
import com.osler.app.ui.icons.LCalculator
import com.osler.app.ui.icons.LChartColumn
import com.osler.app.ui.icons.LCheck
import com.osler.app.ui.icons.LChevronDown
import com.osler.app.ui.icons.LChevronLeft
import com.osler.app.ui.icons.LChevronRight
import com.osler.app.ui.icons.LChevronUp
import com.osler.app.ui.icons.LCircle
import com.osler.app.ui.icons.LCircleCheck
import com.osler.app.ui.icons.LCircleHelp
import com.osler.app.ui.icons.LClock
import com.osler.app.ui.icons.LCopy
import com.osler.app.ui.icons.LDownload
import com.osler.app.ui.icons.LEllipsis
import com.osler.app.ui.icons.LFeather
import com.osler.app.ui.icons.LFileText
import com.osler.app.ui.icons.LFilter
import com.osler.app.ui.icons.LFolderOpen
import com.osler.app.ui.icons.LGraduationCap
import com.osler.app.ui.icons.LHighlighter
import com.osler.app.ui.icons.LHistory
import com.osler.app.ui.icons.LHouse
import com.osler.app.ui.icons.LInfo
import com.osler.app.ui.icons.LLayers
import com.osler.app.ui.icons.LLayoutDashboard
import com.osler.app.ui.icons.LLibraryBig
import com.osler.app.ui.icons.LLightbulb
import com.osler.app.ui.icons.LListChecks
import com.osler.app.ui.icons.LMenu
import com.osler.app.ui.icons.LMinus
import com.osler.app.ui.icons.LMonitor
import com.osler.app.ui.icons.LMoon
import com.osler.app.ui.icons.LNotebookPen
import com.osler.app.ui.icons.LPalette
import com.osler.app.ui.icons.LPill
import com.osler.app.ui.icons.LPlay
import com.osler.app.ui.icons.LPlus
import com.osler.app.ui.icons.LRotateCcw
import com.osler.app.ui.icons.LScanSearch
import com.osler.app.ui.icons.LSearch
import com.osler.app.ui.icons.LSettings
import com.osler.app.ui.icons.LShare2
import com.osler.app.ui.icons.LShuffle
import com.osler.app.ui.icons.LSlidersHorizontal
import com.osler.app.ui.icons.LSparkles
import com.osler.app.ui.icons.LStar
import com.osler.app.ui.icons.LStethoscope
import com.osler.app.ui.icons.LSun
import com.osler.app.ui.icons.LTimer
import com.osler.app.ui.icons.LTrash2
import com.osler.app.ui.icons.LTrophy
import com.osler.app.ui.icons.LType
import com.osler.app.ui.icons.LX

/**
 * Icon style currently in use, mirrored from settings so icon getters can stay plain (non-composable)
 * and be used from enums and list builders as well as from composition.
 * 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Sharp, 4 = Lucide, 5 = Line (Baton), 6 = Glyph
 * (Sleeve). The last two are built in [pick]; see IconStyles.kt.
 */
object IconStyle {
    /** Number of styles on offer; keep in step with `IconStyleLabels` in Settings. */
    const val COUNT = 7

    var current: Int = 0

    fun isLucide(): Boolean = current == 4
}

/**
 * Drop-in replacement for Material's `Icons` object. Import it as `Icons` and every existing
 * `Icons.Rounded.X` call keeps working, but follows the icon style chosen in Settings.
 */
object OslerIcons {
    object Rounded {
        val Home: ImageVector get() = pick("Home", LHouse, Icons.Rounded.Home)
        val LibraryBooks: ImageVector get() = pick("LibraryBooks", LLibraryBig, Icons.Rounded.LibraryBooks)
        val Calculate: ImageVector get() = pick("Calculate", LCalculator, Icons.Rounded.Calculate)
        val Settings: ImageVector get() = pick("Settings", LSettings, Icons.Rounded.Settings)
        val Dashboard: ImageVector get() = pick("Dashboard", LLayoutDashboard, Icons.Rounded.Dashboard)
        val Bookmark: ImageVector get() = pick("Bookmark", LBookmark, Icons.Rounded.Bookmark)
        val BookmarkBorder: ImageVector get() = pick("BookmarkBorder", LBookmarkBorder, Icons.Rounded.BookmarkBorder)
        val Check: ImageVector get() = pick("Check", LCheck, Icons.Rounded.Check)
        val CheckCircle: ImageVector get() = pick("CheckCircle", LCircleCheck, Icons.Rounded.CheckCircle)
        val Circle: ImageVector get() = pick("Circle", LCircle, Icons.Rounded.Circle)
        val Close: ImageVector get() = pick("Close", LX, Icons.Rounded.Close)
        val EditNote: ImageVector get() = pick("EditNote", LNotebookPen, Icons.Rounded.EditNote)
        val Description: ImageVector get() = pick("Description", LFileText, Icons.Rounded.Description)
        val Tune: ImageVector get() = pick("Tune", LSlidersHorizontal, Icons.Rounded.Tune)
        val Search: ImageVector get() = pick("Search", LSearch, Icons.Rounded.Search)
        val Style: ImageVector get() = pick("Style", LLayers, Icons.Rounded.Style)
        val MenuBook: ImageVector get() = pick("MenuBook", LBookOpen, Icons.Rounded.MenuBook)
        val ChevronRight: ImageVector get() = pick("ChevronRight", LChevronRight, Icons.Rounded.ChevronRight)
        val ChevronLeft: ImageVector get() = pick("ChevronLeft", LChevronLeft, Icons.Rounded.ChevronLeft)
        val ExpandMore: ImageVector get() = pick("ExpandMore", LChevronDown, Icons.Rounded.ExpandMore)
        val ExpandLess: ImageVector get() = pick("ExpandLess", LChevronUp, Icons.Rounded.ExpandLess)
        val Replay: ImageVector get() = pick("Replay", LRotateCcw, Icons.Rounded.Replay)
        val School: ImageVector get() = pick("School", LGraduationCap, Icons.Rounded.School)
        val FileDownload: ImageVector get() = pick("FileDownload", LDownload, Icons.Rounded.FileDownload)
        val SaveAlt: ImageVector get() = pick("SaveAlt", LDownload, Icons.Rounded.FileDownload)
        val Upload: ImageVector get() = pick("Upload", Icons.Rounded.Upload, Icons.Rounded.Upload)
        val AutoAwesome: ImageVector get() = pick("AutoAwesome", LSparkles, Icons.Rounded.AutoAwesome)
        val Remove: ImageVector get() = pick("Remove", LMinus, Icons.Rounded.Remove)
        val Add: ImageVector get() = pick("Add", LPlus, Icons.Rounded.Add)
        val PlayArrow: ImageVector get() = pick("PlayArrow", LPlay, Icons.Rounded.PlayArrow)
        val Medication: ImageVector get() = pick("Medication", LPill, Icons.Rounded.Medication)
        val Info: ImageVector get() = pick("Info", LInfo, Icons.Rounded.Info)
        val Checklist: ImageVector get() = pick("Checklist", LListChecks, Icons.Rounded.Checklist)
        val AutoStories: ImageVector get() = pick("AutoStories", LBookOpen, Icons.Rounded.AutoStories)
        val Shuffle: ImageVector get() = pick("Shuffle", LShuffle, Icons.Rounded.Shuffle)
        val Schedule: ImageVector get() = pick("Schedule", LClock, Icons.Rounded.Schedule)
        val MoreHoriz: ImageVector get() = pick("MoreHoriz", LEllipsis, Icons.Rounded.MoreHoriz)
        val MedicalInformation: ImageVector get() = pick("MedicalInformation", LStethoscope, Icons.Rounded.MedicalInformation)
        val ManageSearch: ImageVector get() = pick("ManageSearch", LScanSearch, Icons.Rounded.ManageSearch)
        val Lightbulb: ImageVector get() = pick("Lightbulb", LLightbulb, Icons.Rounded.Lightbulb)
        val Highlight: ImageVector get() = pick("Highlight", LHighlighter, Icons.Rounded.Highlight)
        val FilterList: ImageVector get() = pick("FilterList", LFilter, Icons.Rounded.FilterList)
        val Delete: ImageVector get() = pick("Delete", LTrash2, Icons.Rounded.Delete)
        val DeleteOutline: ImageVector get() = pick("DeleteOutline", LTrash2, Icons.Rounded.DeleteOutline)

        // Extra icons used by newer study features.
        val Trophy: ImageVector get() = pick("Trophy", LTrophy, Icons.Rounded.EmojiEvents)
        val Timer: ImageVector get() = pick("Timer", LTimer, Icons.Rounded.Timer)
        val Chart: ImageVector get() = pick("Chart", LChartColumn, Icons.Rounded.BarChart)
        val Palette: ImageVector get() = pick("Palette", LPalette, Icons.Rounded.Palette)
        val Type: ImageVector get() = pick("Type", LType, Icons.Rounded.FormatSize)
        val History: ImageVector get() = pick("History", LHistory, Icons.Rounded.History)
        val Archive: ImageVector get() = pick("Archive", LArchive, Icons.Rounded.Archive)
        val Copy: ImageVector get() = pick("Copy", LCopy, Icons.Rounded.ContentCopy)
        val Share: ImageVector get() = pick("Share", LShare2, Icons.Rounded.Share)
        val Star: ImageVector get() = pick("Star", LStar, Icons.Rounded.Star)
        val Feather: ImageVector get() = pick("Feather", LFeather, Icons.Rounded.Create)
        val Help: ImageVector get() = pick("Help", LCircleHelp, Icons.Rounded.HelpOutline)
        val Menu: ImageVector get() = pick("Menu", LMenu, Icons.Rounded.Menu)
        val Folder: ImageVector get() = pick("Folder", LFolderOpen, Icons.Rounded.FolderOpen)
        val Sun: ImageVector get() = pick("Sun", LSun, Icons.Rounded.LightMode)
        val Moon: ImageVector get() = pick("Moon", LMoon, Icons.Rounded.DarkMode)
        val Monitor: ImageVector get() = pick("Monitor", LMonitor, Icons.Rounded.Computer)
        val BookmarkCheck: ImageVector get() = pick("BookmarkCheck", LBookmarkCheck, Icons.Rounded.Bookmark)
        val Insights: ImageVector get() = pick("Insights", LChartColumn, Icons.Rounded.Insights)
        val TaskAlt: ImageVector get() = pick("TaskAlt", LCircleCheck, Icons.Rounded.TaskAlt)
        val Timelapse: ImageVector get() = pick("Timelapse", LTimer, Icons.Rounded.Timelapse)
        val Quiz: ImageVector get() = pick("Quiz", LCircleHelp, Icons.Rounded.Quiz)
    }

    object Filled {
        val Home: ImageVector get() = pick("Home", LHouse, Icons.Filled.Home)
        val LibraryBooks: ImageVector get() = pick("LibraryBooks", LLibraryBig, Icons.Filled.LibraryBooks)
        val Calculate: ImageVector get() = pick("Calculate", LCalculator, Icons.Filled.Calculate)
        val Settings: ImageVector get() = pick("Settings", LSettings, Icons.Filled.Settings)
        val Dashboard: ImageVector get() = pick("Dashboard", LLayoutDashboard, Icons.Filled.Dashboard)
        val Bookmark: ImageVector get() = pick("Bookmark", LBookmark, Icons.Filled.Bookmark)
    }

    object Outlined {
        val Home: ImageVector get() = pick("Home", LHouse, Icons.Outlined.Home)
        val LibraryBooks: ImageVector get() = pick("LibraryBooks", LLibraryBig, Icons.Outlined.LibraryBooks)
        val Calculate: ImageVector get() = pick("Calculate", LCalculator, Icons.Outlined.Calculate)
        val Settings: ImageVector get() = pick("Settings", LSettings, Icons.Outlined.Settings)
        val Dashboard: ImageVector get() = pick("Dashboard", LLayoutDashboard, Icons.Outlined.Dashboard)
        val Bookmark: ImageVector get() = pick("Bookmark", LBookmark, Icons.Outlined.Bookmark)
    }

    object Sharp {
        val Home: ImageVector get() = pick("Home", LHouse, Icons.Sharp.Home)
        val LibraryBooks: ImageVector get() = pick("LibraryBooks", LLibraryBig, Icons.Sharp.LibraryBooks)
        val Calculate: ImageVector get() = pick("Calculate", LCalculator, Icons.Sharp.Calculate)
        val Settings: ImageVector get() = pick("Settings", LSettings, Icons.Sharp.Settings)
        val Dashboard: ImageVector get() = pick("Dashboard", LLayoutDashboard, Icons.Sharp.Dashboard)
        val Bookmark: ImageVector get() = pick("Bookmark", LBookmark, Icons.Sharp.Bookmark)
        val Search: ImageVector get() = pick("Search", LSearch, Icons.Sharp.Search)
        val Close: ImageVector get() = pick("Close", LX, Icons.Sharp.Close)
        val ChevronRight: ImageVector get() = pick("ChevronRight", LChevronRight, Icons.Sharp.ChevronRight)
        val AutoAwesome: ImageVector get() = pick("AutoAwesome", LSparkles, Icons.Sharp.AutoAwesome)
        val Delete: ImageVector get() = pick("Delete", LTrash2, Icons.Sharp.Delete)
        val Description: ImageVector get() = pick("Description", LFileText, Icons.Sharp.Description)
        val EditNote: ImageVector get() = pick("EditNote", LNotebookPen, Icons.Sharp.EditNote)
        val MenuBook: ImageVector get() = pick("MenuBook", LBookOpen, Icons.Sharp.MenuBook)
        val Style: ImageVector get() = pick("Style", LLayers, Icons.Sharp.Style)
        val Tune: ImageVector get() = pick("Tune", LSlidersHorizontal, Icons.Sharp.Tune)
    }

    object AutoMirrored {
        object Rounded {
            val MenuBook: ImageVector get() = pick("MenuBook", LBookOpen, Icons.AutoMirrored.Rounded.MenuBook)
            val LibraryBooks: ImageVector get() = pick("LibraryBooks", LLibraryBig, Icons.AutoMirrored.Rounded.LibraryBooks)
            val KeyboardArrowRight: ImageVector get() = pick("KeyboardArrowRight", LChevronRight, Icons.AutoMirrored.Rounded.KeyboardArrowRight)
            val ArrowBack: ImageVector get() = pick("ArrowBack", LArrowLeft, Icons.AutoMirrored.Rounded.ArrowBack)
        }
    }
}
