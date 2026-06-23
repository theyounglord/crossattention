package com.topicsync.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

/** Content-addressed local file store. Bytes are keyed by sha256 so identical files dedupe. */
class BlobStore(private val context: Context) {

    data class Meta(val hash: String, val size: Long, val filename: String, val mime: String)

    private val dir: File by lazy { File(context.filesDir, "blobs").apply { mkdirs() } }

    fun fileFor(hash: String): File = File(dir, hash)
    fun has(hash: String): Boolean = fileFor(hash).exists()

    /** Copies a picked file into the store, returning its content hash + metadata. */
    fun ingest(uri: Uri): Meta {
        val cr = context.contentResolver
        var name = "file"; var mime = cr.getType(uri) ?: "application/octet-stream"; var size = 0L
        cr.query(uri, null, null, null, null)?.use { c ->
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (ni >= 0) name = c.getString(ni) ?: name
                if (si >= 0) size = c.getLong(si)
            }
        }
        val tmp = File.createTempFile("ingest", null, context.cacheDir)
        val md = MessageDigest.getInstance("SHA-256")
        cr.openInputStream(uri)!!.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    md.update(buf, 0, n); out.write(buf, 0, n)
                }
            }
        }
        val hash = md.digest().joinToString("") { "%02x".format(it) }
        if (size == 0L) size = tmp.length()
        val dest = fileFor(hash)
        if (!dest.exists()) tmp.renameTo(dest) else tmp.delete()
        return Meta(hash, size, name, mime)
    }

    fun write(hash: String, bytes: ByteArray) { if (!has(hash)) fileFor(hash).writeBytes(bytes) }
    fun read(hash: String): ByteArray? = fileFor(hash).takeIf { it.exists() }?.readBytes()
}
