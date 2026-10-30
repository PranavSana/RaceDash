package com.sana.racedash.ui.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.CalendarContract
import android.widget.Toast
import com.sana.racedash.CalendarEventData
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share via"))
}

/** Opens the user's calendar app with a prefilled event. No calendar permission: the user reviews and saves it there. */
fun addToCalendar(context: Context, event: CalendarEventData) {
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.startMillis)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis)
        .putExtra(CalendarContract.Events.TITLE, event.title)
        .putExtra(CalendarContract.Events.DESCRIPTION, event.description)
    event.location?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    try { context.startActivity(intent) }
    catch (_: ActivityNotFoundException) { Toast.makeText(context, "No calendar app found", Toast.LENGTH_SHORT).show() }
}

/** Android 13+ shows its own "copied" confirmation; earlier versions get a short toast. */
fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

/** Every card exports at the same 4:5 size regardless of the phone's density. */
internal const val EXPORT_WIDTH_PX = 1080
internal const val EXPORT_HEIGHT_PX = 1350

/** [text] (e.g. a short caption and the canonical RaceDash link) travels with the image where the target app supports it. */
suspend fun shareGraphicsLayer(context: Context, graphicsLayer: GraphicsLayer, fileLabel: String, text: String? = null) {
    val imageBitmap = graphicsLayer.toImageBitmap()
    val captured: Bitmap = imageBitmap.asAndroidBitmap()
    val bitmap = if (captured.width == EXPORT_WIDTH_PX && captured.height == EXPORT_HEIGHT_PX) captured
        else Bitmap.createScaledBitmap(captured, EXPORT_WIDTH_PX, EXPORT_HEIGHT_PX, true)

    val cachePath = File(context.cacheDir, "shared_images")
    cachePath.mkdirs()
    val file = File(cachePath, "${fileLabel}_${System.currentTimeMillis()}.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }

    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )

    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        text?.let { putExtra(Intent.EXTRA_TEXT, it) }
        clipData = ClipData.newRawUri(fileLabel, uri) // lets the chooser preview the card and grants read access
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "Share via"))
}
