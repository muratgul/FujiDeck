package com.muratgul.xt5tether.discovery

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant

/**
 * Local-only crash and error log recorder (never transmits telemetry).
 * Users can optionally share the saved file from the connection screen.
 */
object CrashLogger {
    private const val LOG_DIR = "logs"
    private const val CRASH_FILE = "xt5_crash_latest.txt"

    @Volatile
    private var installed = false

    @Synchronized
    fun install(appContext: Context) {
        if (installed) return
        val context = appContext.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                writeCrashReport(context, thread.name, throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
        installed = true
    }

    fun writeCrashReport(context: Context, threadName: String, throwable: Throwable): File {
        val dir = File(context.filesDir, LOG_DIR)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, CRASH_FILE)
        val content = buildString {
            appendLine("=== FujiDeck Yerel Hata / Çökme Raporu ===")
            appendLine("Zaman: ${Instant.now()}")
            appendLine("Cihaz: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine()
            appendLine(throwable.stackTraceToString())
        }
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    fun getLatestCrashLog(context: Context): File? {
        val file = File(File(context.filesDir, LOG_DIR), CRASH_FILE)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun clearCrashLog(context: Context) {
        runCatching {
            File(File(context.filesDir, LOG_DIR), CRASH_FILE).delete()
        }
    }

    fun createShareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "FujiDeck Hata Logu")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
