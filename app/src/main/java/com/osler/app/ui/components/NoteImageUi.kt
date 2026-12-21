package com.osler.app.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.ImagePick
import com.osler.app.data.NOTE_IMAGE_MAX_COUNT
import com.osler.app.data.composeNote
import com.osler.app.data.decodeNoteImage
import com.osler.app.data.noteEditorText
import com.osler.app.data.noteImageFromText
import com.osler.app.data.noteImages
import com.osler.app.data.notePlainText
import com.osler.app.data.prepareNoteImage
import com.osler.app.ui.components.OslerIcons as Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The note image pieces are shared by the Notebook, reader and quiz note editors so a picture added
 * in one place looks and behaves the same in the others. All of them operate on the stored note
 * string: pictures live inside bounded inline tokens, so text edits keep them and backups carry them.
 */

/** One decoded thumbnail. Decoding happens off the main thread and at a reduced sample size. */
@Composable
fun NoteImageView(dataUrl: String, modifier: Modifier = Modifier) {
    var bitmap by remember(dataUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(dataUrl) {
        bitmap = withContext(Dispatchers.IO) { decodeNoteImage(dataUrl) }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "Image in note",
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(modifier, Alignment.Center) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** Read-only note rendering: plain text followed by up to three thumbnails (+N for the rest). */
@Composable
fun NoteDisplay(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = Int.MAX_VALUE,
) {
    val images = remember(text) { noteImages(text) }
    val plain = remember(text) { notePlainText(text) }
    Column(modifier) {
        if (plain.isNotBlank()) {
            Text(plain, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        if (images.isNotEmpty()) {
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                images.take(3).forEach { url ->
                    NoteImageView(url, Modifier.size(88.dp).clip(MaterialTheme.shapes.small))
                }
                if (images.size > 3) {
                    Text(
                        "+${images.size - 3}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Add / paste / remove buttons plus thumbnails, for use inside a note editor card. */
@Composable
fun NoteImageControls(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun attach(url: String) {
        val images = noteImages(value)
        if (images.size >= NOTE_IMAGE_MAX_COUNT) {
            onMessage("A note holds at most $NOTE_IMAGE_MAX_COUNT images.")
            return
        }
        onChange(composeNote(noteEditorText(value), images + url))
    }

    fun fromUri(uri: Uri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { prepareNoteImage(context, uri) }
            when (result) {
                is ImagePick.Ok -> attach(result.dataUrl)
                is ImagePick.Error -> onMessage(result.message)
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) fromUri(uri)
    }

    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Add image", { pick.launch("image/*") }, filled = false, height = 44.dp)
            PillButton("Paste image", {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip
                val item = clip?.getItemAt(0)
                val uri = item?.uri
                if (uri != null) {
                    fromUri(uri)
                } else {
                    val url = noteImageFromText(item?.text?.toString().orEmpty())
                    if (url != null) attach(url) else onMessage("No image found on the clipboard.")
                }
            }, filled = false, height = 44.dp)
        }
        val images = remember(value) { noteImages(value) }
        if (images.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(images) { index, url ->
                    Box(Modifier.size(88.dp)) {
                        NoteImageView(url, Modifier.size(88.dp).clip(MaterialTheme.shapes.small))
                        Box(Modifier.align(Alignment.TopEnd)) {
                            RoundIconButton(
                                icon = Icons.Rounded.Close,
                                desc = "Remove image ${index + 1}",
                                onClick = {
                                    onChange(composeNote(noteEditorText(value), images.filterIndexed { i, _ -> i != index }))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
