package com.wakecore.app.data.sound

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

class SoundCacheManager(context: Context) {
    private val directory = File(context.createDeviceProtectedStorageContext().filesDir, "sounds")
    private val store = WakeCoreStore.getInstance(context)

    fun cacheFileFor(soundId: String, ext: String = "mp3"): File {
        require(soundId.matches(Regex("[A-Za-z0-9_-]{1,160}")) && ext.matches(Regex("[A-Za-z0-9]{1,12}")))
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Не удалось открыть хранилище")
        return File(directory, "$soundId.$ext")
    }

    fun isCached(soundId: String): Boolean =
        directory.listFiles()?.any { it.nameWithoutExtension == soundId && it.isFile && it.length() > 0 } == true

    internal fun cacheOnline(sound: OnlineMemeSound, input: InputStream): SoundItem {
        val target = cacheFileFor(sound.id)
        val item = SoundItem(sound.id, sound.title, sound.category, SoundSourceType.CACHED_ONLINE,
            localPath = target.absolutePath, remoteUrl = sound.mp3Url)
        return stage { temp ->
            val count = temp.outputStream().use { input.copyTo(it) }
            if (count == 0L) throw IOException("Получен пустой аудиофайл")
            commit(temp, target, item)
        }
    }

    fun importLocalAudio(context: Context, uri: Uri): Result<SoundItem> = runCatching {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }?.takeIf { it.isNotBlank() } ?: "Аудиозапись"
        val id = "local_" + UUID.randomUUID()
        val ext = name.substringAfterLast('.', "audio").takeIf { it.matches(Regex("[A-Za-z0-9]{1,12}")) } ?: "audio"
        val target = cacheFileFor(id, ext)
        val item = SoundItem(id, name, "Импорт", SoundSourceType.LOCAL_URI, isMeme = false)
        stage { temp ->
            val size = resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > COPY_LIMIT) break
                        output.write(buffer, 0, count)
                    }
                    total
                }
            } ?: throw IOException("Не удалось открыть аудиофайл")
            when {
                size == 0L -> throw IOException("Пустой аудиофайл")
                size <= COPY_LIMIT -> commit(temp, target, item.copy(localPath = target.absolutePath,
                    contentUri = Uri.fromFile(target).toString()))
                else -> {
                    // A URI-only alarm must still be readable after the picker grant expires.
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    item.copy(contentUri = uri.toString()).also(store::saveSound)
                }
            }
        }
    }

    private fun stage(write: (File) -> SoundItem): SoundItem {
        val temp = File.createTempFile(".sound-", ".part", directory)
        return try { write(temp) } finally { temp.delete() }
    }

    private fun commit(temp: File, target: File, item: SoundItem): SoundItem = synchronized(lock) {
        val exists = target.isFile && target.length() > 0
        if (!exists && !temp.renameTo(target)) throw IOException("Не удалось сохранить аудиофайл")
        try {
            store.saveSound(item)
        } catch (e: Exception) {
            if (!exists) target.delete()
            throw e
        }
        item
    }

    fun deleteSavedSound(context: Context, sound: SoundItem) {
        synchronized(lock) {
            val library = WakeCoreStore.getInstance(context)
            val actual = library.savedSounds.value.find { it.id == sound.id } ?: return
            library.deleteSound(actual.id)
            actual.localPath?.let { File(it).canonicalFile }?.takeIf {
                it.parentFile == directory.canonicalFile && it.isFile
            }?.let { if (!it.delete()) throw IOException("Не удалось удалить аудиофайл") }
        }
    }

    private companion object {
        const val COPY_LIMIT = 15L * 1024 * 1024
        val lock = Any()
    }
}
