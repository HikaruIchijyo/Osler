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
 * 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Sharp, 4 = Lucide.
 */
object IconStyle {
    var current: Int = 0

    fun isLucide(): Boolean = current == 4
}

private fun lucide(): Boolean = IconStyle.current == 4

/**
 * Drop-in replacement for Material's `Icons` object. Import it as `Icons` and every existing
 * `Icons.Rounded.X` call keeps working, but follows the icon style chosen in Settings.
 */
object OslerIcons {
    object Rounded {
        val Home: ImageVector get() = if (lucide()) LHouse else Icons.Rounded.Home
        val LibraryBooks: ImageVector get() = if (lucide()) LLibraryBig else Icons.Rounded.LibraryBooks
        val Calculate: ImageVector get() = if (lucide()) LCalculator else Icons.Rounded.Calculate
        val Settings: ImageVector get() = if (lucide()) LSettings else Icons.Rounded.Settings
        val Dashboard: ImageVector get() = if (lucide()) LLayoutDashboard else Icons.Rounded.Dashboard
        val Bookmark: ImageVector get() = if (lucide()) LBookmark else Icons.Rounded.Bookmark
        val BookmarkBorder: ImageVector get() = if (lucide()) LBookmark else Icons.Rounded.BookmarkBorder
        val Check: ImageVector get() = if (lucide()) LCheck else Icons.Rounded.Check
        val CheckCircle: ImageVector get() = if (lucide()) LCircleCheck else Icons.Rounded.CheckCircle
        val Circle: ImageVector get() = if (lucide()) LCircle else Icons.Rounded.Circle
        val Close: ImageVector get() = if (lucide()) LX else Icons.Rounded.Close
        val EditNote: ImageVector get() = if (lucide()) LNotebookPen else Icons.Rounded.EditNote
        val Description: ImageVector get() = if (lucide()) LFileText else Icons.Rounded.Description
        val Tune: ImageVector get() = if (lucide()) LSlidersHorizontal else Icons.Rounded.Tune
        val Search: ImageVector get() = if (lucide()) LSearch else Icons.Rounded.Search
        val Style: ImageVector get() = if (lucide()) LLayers else Icons.Rounded.Style
        val MenuBook: ImageVector get() = if (lucide()) LBookOpen else Icons.Rounded.MenuBook
        val ChevronRight: ImageVector get() = if (lucide()) LChevronRight else Icons.Rounded.ChevronRight
        val ChevronLeft: ImageVector get() = if (lucide()) LChevronLeft else Icons.Rounded.ChevronLeft
        val ExpandMore: ImageVector get() = if (lucide()) LChevronDown else Icons.Rounded.ExpandMore
        val ExpandLess: ImageVector get() = if (lucide()) LChevronUp else Icons.Rounded.ExpandLess
        val Replay: ImageVector get() = if (lucide()) LRotateCcw else Icons.Rounded.Replay
        val School: ImageVector get() = if (lucide()) LGraduationCap else Icons.Rounded.School
        val FileDownload: ImageVector get() = if (lucide()) LDownload else Icons.Rounded.FileDownload
        val Upload: ImageVector get() = Icons.Rounded.Upload
        val AutoAwesome: ImageVector get() = if (lucide()) LSparkles else Icons.Rounded.AutoAwesome
        val Remove: ImageVector get() = if (lucide()) LMinus else Icons.Rounded.Remove
        val Add: ImageVector get() = if (lucide()) LPlus else Icons.Rounded.Add
        val PlayArrow: ImageVector get() = if (lucide()) LPlay else Icons.Rounded.PlayArrow
        val Medication: ImageVector get() = if (lucide()) LPill else Icons.Rounded.Medication
        val Info: ImageVector get() = if (lucide()) LInfo else Icons.Rounded.Info
        val Checklist: ImageVector get() = if (lucide()) LListChecks else Icons.Rounded.Checklist
        val AutoStories: ImageVector get() = if (lucide()) LBookOpen else Icons.Rounded.AutoStories
        val Shuffle: ImageVector get() = if (lucide()) LShuffle else Icons.Rounded.Shuffle
        val Schedule: ImageVector get() = if (lucide()) LClock else Icons.Rounded.Schedule
        val MoreHoriz: ImageVector get() = if (lucide()) LEllipsis else Icons.Rounded.MoreHoriz
        val MedicalInformation: ImageVector get() = if (lucide()) LStethoscope else Icons.Rounded.MedicalInformation
        val ManageSearch: ImageVector get() = if (lucide()) LScanSearch else Icons.Rounded.ManageSearch
        val Lightbulb: ImageVector get() = if (lucide()) LLightbulb else Icons.Rounded.Lightbulb
        val Highlight: ImageVector get() = if (lucide()) LHighlighter else Icons.Rounded.Highlight
        val FilterList: ImageVector get() = if (lucide()) LFilter else Icons.Rounded.FilterList
        val Delete: ImageVector get() = if (lucide()) LTrash2 else Icons.Rounded.Delete
        val DeleteOutline: ImageVector get() = if (lucide()) LTrash2 else Icons.Rounded.DeleteOutline

        // Extra icons used by newer study features.
        val Trophy: ImageVector get() = if (lucide()) LTrophy else Icons.Rounded.EmojiEvents
        val Timer: ImageVector get() = if (lucide()) LTimer else Icons.Rounded.Timer
        val Chart: ImageVector get() = if (lucide()) LChartColumn else Icons.Rounded.BarChart
        val Palette: ImageVector get() = if (lucide()) LPalette else Icons.Rounded.Palette
        val Type: ImageVector get() = if (lucide()) LType else Icons.Rounded.FormatSize
        val History: ImageVector get() = if (lucide()) LHistory else Icons.Rounded.History
        val Archive: ImageVector get() = if (lucide()) LArchive else Icons.Rounded.Archive
        val Copy: ImageVector get() = if (lucide()) LCopy else Icons.Rounded.ContentCopy
        val Share: ImageVector get() = if (lucide()) LShare2 else Icons.Rounded.Share
        val Star: ImageVector get() = if (lucide()) LStar else Icons.Rounded.Star
        val Feather: ImageVector get() = if (lucide()) LFeather else Icons.Rounded.Create
        val Help: ImageVector get() = if (lucide()) LCircleHelp else Icons.Rounded.HelpOutline
        val Menu: ImageVector get() = if (lucide()) LMenu else Icons.Rounded.Menu
        val Folder: ImageVector get() = if (lucide()) LFolderOpen else Icons.Rounded.FolderOpen
        val Sun: ImageVector get() = if (lucide()) LSun else Icons.Rounded.LightMode
        val Moon: ImageVector get() = if (lucide()) LMoon else Icons.Rounded.DarkMode
        val Monitor: ImageVector get() = if (lucide()) LMonitor else Icons.Rounded.Computer
        val BookmarkCheck: ImageVector get() = if (lucide()) LBookmarkCheck else Icons.Rounded.Bookmark
        val Insights: ImageVector get() = if (lucide()) LChartColumn else Icons.Rounded.Insights
        val TaskAlt: ImageVector get() = if (lucide()) LCircleCheck else Icons.Rounded.TaskAlt
        val Timelapse: ImageVector get() = if (lucide()) LTimer else Icons.Rounded.Timelapse
        val Quiz: ImageVector get() = if (lucide()) LCircleHelp else Icons.Rounded.Quiz
    }

    object Filled {
        val Home: ImageVector get() = if (lucide()) LHouse else Icons.Filled.Home
        val LibraryBooks: ImageVector get() = if (lucide()) LLibraryBig else Icons.Filled.LibraryBooks
        val Calculate: ImageVector get() = if (lucide()) LCalculator else Icons.Filled.Calculate
        val Settings: ImageVector get() = if (lucide()) LSettings else Icons.Filled.Settings
        val Dashboard: ImageVector get() = if (lucide()) LLayoutDashboard else Icons.Filled.Dashboard
        val Bookmark: ImageVector get() = if (lucide()) LBookmark else Icons.Filled.Bookmark
    }

    object Outlined {
        val Home: ImageVector get() = if (lucide()) LHouse else Icons.Outlined.Home
        val LibraryBooks: ImageVector get() = if (lucide()) LLibraryBig else Icons.Outlined.LibraryBooks
        val Calculate: ImageVector get() = if (lucide()) LCalculator else Icons.Outlined.Calculate
        val Settings: ImageVector get() = if (lucide()) LSettings else Icons.Outlined.Settings
        val Dashboard: ImageVector get() = if (lucide()) LLayoutDashboard else Icons.Outlined.Dashboard
        val Bookmark: ImageVector get() = if (lucide()) LBookmark else Icons.Outlined.Bookmark
    }

    object Sharp {
        val Home: ImageVector get() = if (lucide()) LHouse else Icons.Sharp.Home
        val LibraryBooks: ImageVector get() = if (lucide()) LLibraryBig else Icons.Sharp.LibraryBooks
        val Calculate: ImageVector get() = if (lucide()) LCalculator else Icons.Sharp.Calculate
        val Settings: ImageVector get() = if (lucide()) LSettings else Icons.Sharp.Settings
        val Dashboard: ImageVector get() = if (lucide()) LLayoutDashboard else Icons.Sharp.Dashboard
        val Bookmark: ImageVector get() = if (lucide()) LBookmark else Icons.Sharp.Bookmark
        val Search: ImageVector get() = if (lucide()) LSearch else Icons.Sharp.Search
        val Close: ImageVector get() = if (lucide()) LX else Icons.Sharp.Close
        val ChevronRight: ImageVector get() = if (lucide()) LChevronRight else Icons.Sharp.ChevronRight
        val AutoAwesome: ImageVector get() = if (lucide()) LSparkles else Icons.Sharp.AutoAwesome
        val Delete: ImageVector get() = if (lucide()) LTrash2 else Icons.Sharp.Delete
        val Description: ImageVector get() = if (lucide()) LFileText else Icons.Sharp.Description
        val EditNote: ImageVector get() = if (lucide()) LNotebookPen else Icons.Sharp.EditNote
        val MenuBook: ImageVector get() = if (lucide()) LBookOpen else Icons.Sharp.MenuBook
        val Style: ImageVector get() = if (lucide()) LLayers else Icons.Sharp.Style
        val Tune: ImageVector get() = if (lucide()) LSlidersHorizontal else Icons.Sharp.Tune
    }

    object AutoMirrored {
        object Rounded {
            val MenuBook: ImageVector get() = if (lucide()) LBookOpen else Icons.AutoMirrored.Rounded.MenuBook
            val LibraryBooks: ImageVector get() = if (lucide()) LLibraryBig else Icons.AutoMirrored.Rounded.LibraryBooks
            val KeyboardArrowRight: ImageVector get() = if (lucide()) LChevronRight else Icons.AutoMirrored.Rounded.KeyboardArrowRight
            val ArrowBack: ImageVector get() = if (lucide()) LArrowLeft else Icons.AutoMirrored.Rounded.ArrowBack
        }
    }
}
