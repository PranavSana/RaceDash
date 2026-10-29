package com.sana.racedash.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Raw successful OpenF1 responses. Call disk methods from Dispatchers.IO. */
internal class OpenF1DiskCache(
    private val directory: File,
    private val maxBytes: Long = 40L * 1024 * 1024,
    private val clock: () -> Long = System::currentTimeMillis,
    private val replace: (File, File) -> Boolean = { temporary, target -> temporary.renameTo(target) }
) {
    fun read(path: String): JSONArray? = synchronized(lock(path)) {
        val target = entry(path)
        try {
            if (!target.isFile) return@synchronized null
            val envelope = JSONObject(target.readText(Charsets.UTF_8))
            require(envelope.get("schemaVersion") == 1 && envelope.get("path") == path)
            val timestamp = envelope.get("fetchedAtEpochMs")
            require(timestamp is Number && (timestamp.toString().toLongOrNull() ?: -1L) >= 0)
            val payload = envelope.getJSONArray("payload")
            require(payload.length() > 0)
            runCatching { target.setLastModified(clock()) }
            payload
        } catch (_: Exception) {
            delete(target)
            null
        }
    }

    fun write(path: String, payload: JSONArray): Boolean = synchronized(lock(path)) {
        // Reads use only the striped entry locks, never the write/prune lock.
        synchronized(writeLock) write@{
            var temporary: File? = null
            try {
                if (payload.length() == 0) return@write false
                val now = clock()
                val bytes = JSONObject().put("schemaVersion", 1).put("path", path)
                    .put("fetchedAtEpochMs", now).put("payload", payload)
                    .toString().toByteArray(Charsets.UTF_8)
                if (bytes.size > maxBytes) return@write false
                if (!directory.isDirectory && !directory.mkdirs()) return@write false
                val target = entry(path)
                temporary = File.createTempFile("openf1-${target.nameWithoutExtension}-", ".tmp", directory)
                FileOutputStream(temporary).use { output ->
                    output.write(bytes)
                    output.flush()
                    output.fd.sync()
                }
                // Same-directory rename replaces atomically on Android, including API 24/25.
                if (!replace(temporary, target)) return@write false
                runCatching { target.setLastModified(now) }
                prune(now)
                true
            } catch (_: Exception) {
                false
            } finally {
                temporary?.let(::delete)
            }
        }
    }

    fun remove(path: String) {
        synchronized(lock(path)) { delete(entry(path)) }
    }

    private fun entry(path: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        val key = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, "$key.json")
    }

    private fun prune(now: Long) {
        val owned = directory.listFiles().orEmpty().filter { it.isFile }
        // The write lock excludes live writers in this process. A grace period protects
        // recent interrupted files; only this cache's distinctive temp names are removed.
        owned.filter { temporaryName.matches(it.name) && it.lastModified() < now - 86_400_000L }
            .forEach(::delete)
        val entries = owned.filter { entryName.matches(it.name) }
            .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        var bytes = entries.sumOf { it.length() }
        for (entry in entries) {
            if (bytes <= maxBytes) break
            val length = entry.length()
            if (delete(entry)) bytes -= length
        }
    }

    private fun delete(file: File): Boolean = try {
        file.isFile && file.delete()
    } catch (_: Exception) {
        false
    }

    private fun lock(path: String): Any = entryLocks[(path.hashCode() and Int.MAX_VALUE) % entryLocks.size]

    private companion object {
        val entryLocks = Array(32) { Any() }
        val writeLock = Any()
        val entryName = Regex("[a-f0-9]{64}\\.json")
        val temporaryName = Regex("openf1-[a-f0-9]{64}-[0-9]+\\.tmp")
    }
}
