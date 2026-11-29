package dev.krishnabuilds.fitness.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What a backup file says about itself. */
@Serializable
data class BackupManifest(
    val format: Int,
    val dbVersion: Int,
    /** Epoch milliseconds. */
    val createdAt: Long,
    val profiles: Int,
    val photos: Int,
)

/** One setting, typed, so it can be written back as what it was. */
@Serializable
data class SettingValue(val type: String, val value: String)

/** A backup that was read and checked, ready to restore. */
class StagedBackup internal constructor(val manifest: BackupManifest, internal val dir: File)

/** Every way a restore can be refused, each with a message fit to show. */
class BackupException(message: String) : Exception(message)

/**
 * Everything on this phone in one zip: a clean copy of the database (`VACUUM INTO`,
 * so the file is consistent without closing anything), the progress photos, and the
 * settings that make sense on another phone. The AI token is never included: it is
 * encrypted with a key that lives only in this phone's keystore.
 *
 * A restore is staged and checked first (entry names, sizes, the manifest, the
 * database's version and integrity), and only then replaces anything. The app must
 * restart afterwards, because the open database is closed to swap the file.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val dataStore: DataStore<Preferences>,
    private val clock: Clock,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val photoDir: File get() = File(context.filesDir, PhotoStore.DIR)

    suspend fun export(out: OutputStream): BackupManifest = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "backup-${System.nanoTime()}.db")
        try {
            tmp.delete()
            db.openHelper.writableDatabase.execSQL("VACUUM INTO '${tmp.absolutePath.replace("'", "''")}'")
            val profiles = SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
                d.rawQuery("SELECT COUNT(*) FROM profiles", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }
            val photos = photoDir.listFiles { f -> f.isFile && PHOTO_NAME.matches(f.name) }.orEmpty().sortedBy { it.name }
            val manifest = BackupManifest(FORMAT, AppDatabase.VERSION, Instant.now(clock).toEpochMilli(), profiles, photos.size)
            ZipOutputStream(out.buffered()).use { zip ->
                zip.entry(MANIFEST) { it.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray()) }
                zip.entry(SETTINGS) { it.write(json.encodeToString(settingsSerializer, exportSettings()).toByteArray()) }
                zip.entry(DATABASE) { o -> tmp.inputStream().use { it.copyTo(o) } }
                // JPEGs don't shrink; store them as they are.
                photos.forEach { f -> zip.entry("$PHOTOS_PREFIX${f.name}", stored = f) { o -> f.inputStream().use { it.copyTo(o) } } }
            }
            manifest
        } finally {
            tmp.delete()
        }
    }

    /** Unpacks [input] into a private folder and checks everything, changing nothing. */
    suspend fun stage(input: InputStream): StagedBackup = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, STAGING).apply { deleteRecursively(); mkdirs() }
        try {
            var total = 0L
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    val allowed = name == MANIFEST || name == SETTINGS || name == DATABASE ||
                        (name.startsWith(PHOTOS_PREFIX) && PHOTO_NAME.matches(name.removePrefix(PHOTOS_PREFIX)))
                    if (!allowed) throw BackupException("This isn't a backup from this app (it contains \"${name.take(60)}\").")
                    val limit = if (name == DATABASE) MAX_DB_BYTES else if (name.startsWith(PHOTOS_PREFIX)) MAX_PHOTO_BYTES else MAX_SMALL_BYTES
                    val target = File(dir, name).apply { parentFile?.mkdirs() }
                    val written = target.outputStream().use { copyLimited(zip, it, limit) }
                    total += written
                    if (total > MAX_TOTAL_BYTES) throw BackupException("The backup is too large.")
                }
            }
            val manifestFile = File(dir, MANIFEST)
            if (!manifestFile.exists() || !File(dir, DATABASE).exists()) throw BackupException("This isn't a backup from this app.")
            val manifest = runCatching { json.decodeFromString(BackupManifest.serializer(), manifestFile.readText()) }
                .getOrElse { throw BackupException("The backup's description can't be read.") }
            if (manifest.format != FORMAT) throw BackupException("This backup is in a format this version can't read. Update the app first.")
            if (manifest.dbVersion > AppDatabase.VERSION) throw BackupException("This backup is from a newer version of the app. Update the app first.")
            if (manifest.dbVersion < 1) throw BackupException("The backup's description is damaged.")
            checkDatabase(File(dir, DATABASE), manifest.dbVersion)
            File(dir, SETTINGS).takeIf { it.exists() }?.let { f ->
                runCatching { json.decodeFromString(settingsSerializer, f.readText()) }.getOrElse { throw BackupException("The backup's settings can't be read.") }
            }
            StagedBackup(manifest, dir)
        } catch (e: BackupException) {
            dir.deleteRecursively()
            throw e
        } catch (e: java.util.zip.ZipException) {
            dir.deleteRecursively()
            throw BackupException("The file isn't a valid backup, or it's damaged.")
        }
    }

    /**
     * Replaces this phone's data with [staged]. Closes the database: the caller must
     * restart the app straight after (see [dev.krishnabuilds.fitness.ui.profiles.restartApp]).
     */
    suspend fun restore(staged: StagedBackup) = withContext(Dispatchers.IO) {
        val settings = File(staged.dir, SETTINGS).takeIf { it.exists() }?.let { json.decodeFromString(settingsSerializer, it.readText()) }
        db.close()
        val live = context.getDatabasePath(AppDatabase.NAME)
        listOf("", "-wal", "-shm", "-journal").forEach { File(live.path + it).delete() }
        File(staged.dir, DATABASE).copyTo(live, overwrite = true)

        val oldPhotos = File(context.filesDir, "${PhotoStore.DIR}.old").apply { deleteRecursively() }
        if (photoDir.exists()) photoDir.renameTo(oldPhotos)
        val newPhotos = File(staged.dir, PHOTOS_PREFIX.trimEnd('/'))
        photoDir.mkdirs()
        newPhotos.listFiles().orEmpty().forEach { it.copyTo(File(photoDir, it.name), overwrite = true) }
        oldPhotos.deleteRecursively()

        if (settings != null) importSettings(settings)
        staged.dir.deleteRecursively()
    }

    fun discard(staged: StagedBackup) { staged.dir.deleteRecursively() }

    private fun checkDatabase(file: File, version: Int) {
        val ok = runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
                val v = d.rawQuery("PRAGMA user_version", null).use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }
                val integrity = d.rawQuery("PRAGMA integrity_check", null).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
                val hasProfiles = d.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'profiles'", null).use { it.count == 1 }
                v == version && integrity == "ok" && hasProfiles
            }
        }.getOrDefault(false)
        if (!ok) throw BackupException("The backup's database is damaged, so nothing was changed.")
    }

    private suspend fun exportSettings(): Map<String, SettingValue> =
        dataStore.data.first().asMap().mapNotNull { (k, v) ->
            if (k.name in NEVER_EXPORTED) return@mapNotNull null
            val typed = when (v) {
                is String -> SettingValue("string", v)
                is Long -> SettingValue("long", v.toString())
                is Int -> SettingValue("int", v.toString())
                is Boolean -> SettingValue("boolean", v.toString())
                else -> null
            }
            typed?.let { k.name to it }
        }.toMap()

    /** Replaces every setting except this phone's AI token, which stays as it was. */
    private suspend fun importSettings(settings: Map<String, SettingValue>) {
        dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name !in NEVER_EXPORTED }.forEach { prefs.remove(it) }
            settings.forEach { (name, s) ->
                if (name in NEVER_EXPORTED) return@forEach
                when (s.type) {
                    "string" -> prefs[stringPreferencesKey(name)] = s.value
                    "long" -> s.value.toLongOrNull()?.let { prefs[longPreferencesKey(name)] = it }
                    "int" -> s.value.toIntOrNull()?.let { prefs[intPreferencesKey(name)] = it }
                    "boolean" -> prefs[booleanPreferencesKey(name)] = s.value.toBoolean()
                }
            }
        }
    }

    private inline fun ZipOutputStream.entry(name: String, stored: File? = null, write: (OutputStream) -> Unit) {
        val e = ZipEntry(name)
        if (stored != null) {
            e.method = ZipEntry.STORED
            e.size = stored.length()
            e.compressedSize = stored.length()
            e.crc = java.util.zip.CRC32().also { crc -> stored.inputStream().use { s -> val b = ByteArray(8192); while (true) { val n = s.read(b); if (n < 0) break; crc.update(b, 0, n) } } }.value
        }
        putNextEntry(e)
        write(this)
        closeEntry()
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long): Long {
        val buf = ByteArray(64 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) return n
            n += r
            if (n > limit) throw BackupException("A file in the backup is too large.")
            out.write(buf, 0, r)
        }
    }

    companion object {
        const val FORMAT = 1
        const val MANIFEST = "manifest.json"
        const val SETTINGS = "settings.json"
        const val DATABASE = "fitness.db"
        const val PHOTOS_PREFIX = "progress/"
        private const val STAGING = "restore-staging"
        private val PHOTO_NAME = Regex("""[A-Za-z0-9_-]{1,80}\.jpg""")
        private const val MAX_DB_BYTES = 256L * 1024 * 1024
        private const val MAX_PHOTO_BYTES = 20L * 1024 * 1024
        private const val MAX_SMALL_BYTES = 1L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 4L * 1024 * 1024 * 1024
        /** Encrypted with this phone's keystore: useless elsewhere, and a secret. The
         *  mode and the request counters belong with the secret, so they stay too. */
        val NEVER_EXPORTED = setOf(
            "ai_token_encrypted", "ai_token_sha256",
            "ai_api_key_encrypted", "ai_api_key_hint", "ai_mode",
            "ai_limit_hour", "ai_limit_hour_count", "ai_limit_day", "ai_limit_day_count",
        )
        private val settingsSerializer = MapSerializer(String.serializer(), SettingValue.serializer())
    }
}
