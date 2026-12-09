package app.focusgate.data

import app.focusgate.core.LimitedApp
import app.focusgate.core.UsageState
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredLimit(val pkg: String, val label: String, val limitMs: Long)

@Serializable
private data class StoredLimits(val limits: List<StoredLimit> = emptyList())

/**
 * Plain JSON files in the app's private storage. Nothing leaves the device (the app holds no INTERNET permission).
 * Writes go to a temp file first and are moved into place, so a crash mid-write never leaves a half-written file.
 */
class FocusStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val limitsFile get() = File(dir, "limits.json")
    private val usageFile get() = File(dir, "usage.json")

    fun loadLimits(): List<LimitedApp> = read(limitsFile) {
        json.decodeFromString<StoredLimits>(it).limits.map { s -> LimitedApp(s.pkg, s.label, s.limitMs) }
    } ?: emptyList()

    fun saveLimits(limits: List<LimitedApp>) = write(
        limitsFile,
        json.encodeToString(StoredLimits(limits.map { StoredLimit(it.pkg, it.label, it.limitMs) })),
    )

    fun loadUsage(): UsageState? = read(usageFile) { json.decodeFromString<UsageState>(it) }

    fun saveUsage(state: UsageState) = write(usageFile, json.encodeToString(state))

    private fun <T> read(file: File, decode: (String) -> T): T? =
        try {
            if (file.exists()) decode(file.readText()) else null
        } catch (_: Exception) {
            null // unreadable or corrupt: start clean rather than crash
        }

    private fun write(file: File, text: String) {
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(text)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
