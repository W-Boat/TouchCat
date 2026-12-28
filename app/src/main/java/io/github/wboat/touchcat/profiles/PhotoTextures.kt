package io.github.wboat.touchcat.profiles

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Fixed-size CatCursorNew atlases. All file operations run off the UI thread. */
internal class PhotoTextures(parent: File) {
    private val root = File(parent, "cattex")

    internal fun readAtlas(input: InputStream): ByteArray {
        val bytes = ByteArray(32 + 384 * 256 * 3)
        DataInputStream(input).readFully(bytes)
        require(input.read() == -1)
        require(bytes.copyOfRange(0, 8).contentEquals("CATUV101".toByteArray()))
        require(bytes.copyOfRange(8, 12).contentEquals(byteArrayOf(-128, 1, 0, 1)))
        require((18..31).all { bytes[it].toInt() == 0 })
        return bytes
    }

    private fun digest(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    private fun file(id: String): File {
        require(id.length == 64 && id.all { it in 'a'..'f' || it in '0'..'9' })
        return File(root, "$id.cattex")
    }

    fun load(id: String): ByteArray? {
        if (id.isEmpty()) return null
        return try { file(id).inputStream().use(::readAtlas).takeIf { digest(it) == id } }
        catch (_: java.io.IOException) { null }
        catch (_: IllegalArgumentException) { null }
    }

    private fun store(id: String, data: ByteArray) {
        if (load(id) != null) return
        check(root.isDirectory || root.mkdirs() || root.isDirectory)
        val temp = File.createTempFile("import-", ".tmp", root)
        try {
            temp.outputStream().use { it.write(data); it.fd.sync() }
            Files.move(temp.toPath(), file(id).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }

    fun importAtlas(input: InputStream): String {
        val data = readAtlas(input)
        return digest(data).also { store(it, data) }
    }

    // Only files named by the manifest are accepted. Never extract a ZIP entry path.
    fun readPack(input: InputStream, available: Int): PetLibraryData {
        val stream = PushbackInputStream(input.buffered())
        val first = stream.read()
        stream.unread(first)
        if (first != 'P'.code) return PetLibraryCodec.read(stream).also { require(it.textures.isEmpty()) }
        ZipInputStream(stream).use { zip ->
            require(zip.nextEntry?.name == "TouchCat.json")
            val pack = PetLibraryCodec.read(zip)
            require(pack.characters.size in 1..available && pack.textures.isNotEmpty())
            val remaining = pack.textures.toMutableSet()
            val imported = mutableMapOf<String, ByteArray>()
            while (remaining.isNotEmpty()) {
                val name = requireNotNull(zip.nextEntry).name
                val id = name.removeSuffix(".cattex")
                require(name == "$id.cattex" && remaining.remove(id))
                val atlas = readAtlas(zip)
                require(digest(atlas) == id)
                imported[id] = atlas
            }
            require(zip.nextEntry == null)
            for ((id, data) in imported) store(id, data)
            return pack
        }
    }

    fun writePack(pack: PetLibraryData, output: OutputStream) {
        val files = pack.textures.associateWith { requireNotNull(load(it)) }
        require(files.isNotEmpty())
        ZipOutputStream(output.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("TouchCat.json"))
            zip.write(PetLibraryCodec.encode(pack).toByteArray())
            zip.closeEntry()
            for ((id, data) in files) {
                zip.putNextEntry(ZipEntry("$id.cattex"))
                zip.write(data)
                zip.closeEntry()
            }
        }
    }

    // Reclaim unreferenced imports on the next process start, after reading both
    // snapshots of the library. Temporary previews and concurrent edits never race GC.
    fun prune(keep: Set<String>) {
        root.listFiles()?.forEach { f ->
            if (f.isFile && (f.extension == "tmp" || (f.extension == "cattex" && f.nameWithoutExtension !in keep))) f.delete()
        }
    }
}

internal val PetLibraryData.textures: Set<String>
    get() = characters.mapNotNullTo(mutableSetOf()) { it.style.texture.takeIf(String::isNotEmpty) }
