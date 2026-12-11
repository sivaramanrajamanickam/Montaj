package app.montaj

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the details of a crash to a file so the app can show it on the next
 * launch and the user can share it, without needing a computer or adb.
 */
object CrashReporter {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(app.filesDir, FILE).writeText(report(app, thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Records a problem that was caught (so the app kept running) for the report. */
    fun note(context: Context, where: String, error: Throwable) {
        runCatching {
            File(context.applicationContext.filesDir, "notes.txt").appendText("[$where] ${stack(error)}\n")
        }
    }

    fun pending(context: Context): String? = File(context.filesDir, FILE).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        File(context.filesDir, "notes.txt").delete()
    }

    private fun stack(e: Throwable): String = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()

    private fun report(context: Context, thread: Thread, e: Throwable): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        val notes = File(context.filesDir, "notes.txt").takeIf { it.exists() }?.readText().orEmpty()
        return buildString {
            appendLine("Montaj crash report")
            appendLine("Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            appendLine("App version: $version")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("RAM: ${mem.totalMem / 1_048_576} MB total, low-RAM device: ${am.isLowRamDevice}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(stack(e))
            if (notes.isNotBlank()) { appendLine(); appendLine("Earlier problems:"); append(notes.takeLast(6000)) }
        }
    }
}
