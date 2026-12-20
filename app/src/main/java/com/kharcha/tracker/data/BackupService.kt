package com.kharcha.tracker.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.security.SecretBox
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backup = a SQLCipher database file encrypted with the user's password (`sqlcipher_export` into an
 * attached, keyed copy). Restore copies every table back into the live database. The live DB runs in
 * TRUNCATE journal mode (see DatabaseModule) so ATTACH is visible on the single connection.
 */
@Singleton
class BackupService @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    private val secrets: SecretBox,
) {
    private fun q(s: String) = "'" + s.replace("'", "''") + "'"

    fun backupTo(out: OutputStream, password: String) {
        require(password.length >= 6) { "Password must be at least 6 characters" }
        val tmp = File(ctx.cacheDir, "kharcha-backup.tmp").also { it.delete() }
        val sdb = db.openHelper.writableDatabase
        try {
            sdb.execSQL("ATTACH DATABASE ${q(tmp.absolutePath)} AS bk KEY ${q(password)}")
            sdb.query("SELECT sqlcipher_export('bk')").use { it.moveToFirst() }
            sdb.execSQL("PRAGMA bk.user_version = ${sdb.version}")
        } finally {
            runCatching { sdb.execSQL("DETACH DATABASE bk") }
        }
        tmp.inputStream().use { it.copyTo(out) }
        tmp.delete()
    }

    /** Throws on wrong password / incompatible version. Existing data is replaced. */
    fun restoreFrom(input: InputStream, password: String) {
        val tmp = File(ctx.cacheDir, "kharcha-restore.tmp").also { it.delete() }
        tmp.outputStream().use { input.copyTo(it) }
        val sdb = db.openHelper.writableDatabase
        try {
            sdb.execSQL("ATTACH DATABASE ${q(tmp.absolutePath)} AS bk KEY ${q(password)}")
            val tables = sdb.query("SELECT name FROM bk.sqlite_master WHERE type='table' AND name NOT IN ('android_metadata','sqlite_sequence','room_master_table')").use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            val version = sdb.query("PRAGMA bk.user_version").use { it.moveToFirst(); it.getInt(0) }
            require(version == sdb.version) { "Backup is from a different app version ($version)" }
            sdb.execSQL("PRAGMA foreign_keys=OFF")
            sdb.beginTransaction()
            try {
                tables.forEach { sdb.execSQL("DELETE FROM main.`$it`") }
                tables.forEach { sdb.execSQL("INSERT INTO main.`$it` SELECT * FROM bk.`$it`") }
                sdb.setTransactionSuccessful()
            } finally {
                sdb.endTransaction()
                sdb.execSQL("PRAGMA foreign_keys=ON")
            }
        } finally {
            runCatching { sdb.execSQL("DETACH DATABASE bk") }
            tmp.delete()
        }
    }

    /** Called by the periodic worker. Keeps the 7 newest files. */
    fun runScheduled(): Boolean {
        val uri = prefs.backupFolderUri?.let(Uri::parse) ?: return false
        val pw = prefs.backupPasswordWrapped?.let { secrets.decrypt(it) } ?: return false
        val dir = DocumentFile.fromTreeUri(ctx, uri) ?: return false
        val name = "kharcha-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".kbak"
        val file = dir.createFile("application/octet-stream", name) ?: return false
        ctx.contentResolver.openOutputStream(file.uri)!!.use { backupTo(it, pw) }
        dir.listFiles().filter { it.name?.startsWith("kharcha-") == true && it.name?.endsWith(".kbak") == true }
            .sortedByDescending { it.name }.drop(7).forEach { it.delete() }
        prefs.lastBackupMillis = System.currentTimeMillis()
        return true
    }

    fun rememberPassword(pw: String) { prefs.backupPasswordWrapped = secrets.encrypt(pw) }
}
