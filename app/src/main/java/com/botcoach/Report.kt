package com.botcoach

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A picture of the Chess.com screen and how it was read, saved in Downloads so it's there even if no share sheet opens. */
object Report {
    const val FOLDER = "Bot Coach"

    /** Saves both files and remembers them. Throws if the phone won't save them. */
    fun save(c: Context, b: Bitmap?, text: String) {
        val at = SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
        val uris = mutableListOf<Uri>()
        if (b != null) uris += put(c, "screen-$at.png", "image/png") { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        uris += put(c, "report-$at.txt", "text/plain") { it.write(text.toByteArray()) }
        Prefs(c).report = uris.joinToString(" ")
    }

    private fun put(c: Context, name: String, type: String, write: (java.io.OutputStream) -> Unit): Uri {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
        }
        val u = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("no room in Downloads")
        (c.contentResolver.openOutputStream(u) ?: error("can't write to Downloads")).use(write)
        return u
    }

    /** The share sheet for the last report, or null if there isn't one. */
    fun share(c: Context): Intent? {
        val uris = ArrayList(Prefs(c).report.split(' ').filter { it.isNotEmpty() }.map(Uri::parse))
        if (uris.isEmpty()) return null
        val i = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return Intent.createChooser(i, "Send report to").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
