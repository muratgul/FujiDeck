package com.muratgul.xt5tether.discovery

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object DiscoveryLogger {
    private const val LOG_DIR = "logs"
    private const val LOG_FILE = "xt5_discovery_latest.txt"

    fun saveLog(context: Context, content: String): File {
        val dir = File(context.filesDir, LOG_DIR)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, LOG_FILE)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    fun createShareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "X-T5 USB/PTP Keşif Logu")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
