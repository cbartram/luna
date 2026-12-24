package engine.exchange

import io.luna.game.persistence.JsonGameSerializer
import io.netty.util.internal.PlatformDependent
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE

/**
 * The folder of the exchange. Whatever a call changes is on the disk, not only in the memory of the system, once it
 * returns. Every call can fail with an [java.io.IOException], and may then have done a part of its work.
 *
 * @author cbartram
 */
internal interface ExchangeDisk {

    /** The names of the files, none if there is no folder. */
    fun list(): List<String>

    /** The contents of a file, or `null` if there is none. */
    fun read(name: String): ByteArray?

    /** The size of a file, 0 if there is none. */
    fun size(name: String): Long

    /** Adds to the end of a file, which is made if there is none. */
    fun append(name: String, bytes: ByteArray)

    /** Cuts a file to a length and forces what is left to the disk. Does nothing if there is no file. */
    fun truncate(name: String, length: Long)

    /** Writes a file in one step, so that it is afterwards either the old one or the new one. */
    fun replace(name: String, contents: String)

    /** Removes a file if it is there. */
    fun delete(name: String)

    /**
     * Keeps nothing, for a server whose players are not saved either.
     */
    object Nowhere : ExchangeDisk {
        override fun list() = emptyList<String>()
        override fun read(name: String): ByteArray? = null
        override fun size(name: String) = 0L
        override fun append(name: String, bytes: ByteArray) = Unit
        override fun truncate(name: String, length: Long) = Unit
        override fun replace(name: String, contents: String) = Unit
        override fun delete(name: String) = Unit
    }
}

/**
 * The files of the exchange in [folder], which is made by the first write.
 *
 * A power cut can take back what was written but not forced. So an append forces the data and the length of the file,
 * a replaced file is forced before it takes the place of the old one, and after a file or folder is made, renamed or
 * removed, the folder that holds it is forced too. Without that, Linux may forget the name although the data is safe.
 * Windows cannot force a folder. NTFS keeps the changes of names in a journal, in the order in which they were made.
 *
 * @param force How a file or a folder is forced to the disk, which a test counts.
 * @author cbartram
 */
internal class FolderDisk(
    private val folder: Path,
    private val force: (FileChannel, Boolean) -> Unit = FileChannel::force
) : ExchangeDisk {

    override fun list(): List<String> =
        if (!Files.exists(folder)) emptyList()
        else Files.list(folder).use { files -> files.map { it.fileName.toString() }.toList() }

    override fun read(name: String): ByteArray? = try {
        Files.readAllBytes(folder.resolve(name))
    } catch (e: NoSuchFileException) {
        null
    }

    override fun size(name: String): Long = try {
        Files.size(folder.resolve(name))
    } catch (e: NoSuchFileException) {
        0
    }

    override fun append(name: String, bytes: ByteArray) {
        makeFolder()
        val file = folder.resolve(name)
        val existed = Files.exists(file)
        FileChannel.open(file, CREATE, WRITE).use { channel ->
            channel.position(channel.size())
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            force(channel, false)
        }
        if (!existed) {
            forceFolder(folder)
            folder.toAbsolutePath().parent?.let(::forceFolder)
        }
    }

    override fun truncate(name: String, length: Long) {
        val file = folder.resolve(name)
        if (!Files.exists(file)) return
        FileChannel.open(file, WRITE).use { channel ->
            channel.truncate(length)
            force(channel, true)
        }
        forceFolder(folder)
    }

    override fun replace(name: String, contents: String) {
        makeFolder()
        JsonGameSerializer.writeAtomically(folder.resolve(name), contents)
    }

    override fun delete(name: String) {
        if (Files.deleteIfExists(folder.resolve(name))) forceFolder(folder)
    }

    private fun makeFolder() {
        if (Files.isDirectory(folder)) return
        val missing = generateSequence(folder.toAbsolutePath()) { it.parent }.takeWhile { !Files.exists(it) }.toList()
        Files.createDirectories(folder)
        missing.forEach { made -> made.parent?.let(::forceFolder) }
    }

    private fun forceFolder(directory: Path) {
        if (PlatformDependent.isWindows()) return
        FileChannel.open(directory, READ).use { force(it, true) }
    }
}
