package dev.kyralabs.pingogram.core.data.account

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Which account slots are on the device, in the order they were added, and the one the screens show
 * (`docs/adr/0031-multiple-accounts.md`). Slot 0, the first account's, is on the device from the first start.
 */
data class AccountRegistry(
    val slots: List<Int>,
    val active: Int,
) {
    init {
        require(active in slots) { "The active slot $active is not on the device" }
    }

    companion object {
        val First = AccountRegistry(slots = listOf(0), active = 0)
    }
}

/**
 * [AccountRegistry] in a small file of `noBackupFilesDir` rather than the settings file: it is read before anything
 * shows, a millisecond for a few bytes, where the settings file's first read takes tens of milliseconds
 * (`docs/PERFORMANCE.md` §2). Blocking: off the main thread.
 */
class AccountRegistryFile(
    private val file: () -> File,
) {
    /** The registry, or [AccountRegistry.First] for a file that is missing or unreadable. */
    fun read(): AccountRegistry = readRecovering().registry

    /**
     * The registry and whether an existing file could not be read as one. A corrupt file
     * must not read as "only the first account": the caller would delete the other slots'
     * storage as leftovers (audit 2026-12-29 core 7), so it keeps them instead.
     */
    fun readRecovering(): ReadResult =
        try {
            val f = file()
            when {
                !f.isFile -> ReadResult(AccountRegistry.First, corrupt = false)
                else -> parse(f.readText())?.let { ReadResult(it, corrupt = false) }
                    ?: ReadResult(AccountRegistry.First, corrupt = true)
            }
        } catch (ignored: Exception) {
            ReadResult(AccountRegistry.First, corrupt = true)
        }

    /** [readRecovering]'s answer: the registry, and whether its file was corrupt. */
    data class ReadResult(
        val registry: AccountRegistry,
        val corrupt: Boolean,
    )

    /**
     * Replaces the file in one step, so a crash never leaves half of it. Serialized, with a
     * temporary file of its own per write: concurrent writes shared one `.tmp` and could
     * move each other's half-written content (audit 2026-12-29 core 8).
     */
    @Synchronized
    fun write(registry: AccountRegistry) {
        val f = file()
        f.parentFile?.mkdirs()
        val temporary = File(f.path + ".tmp." + Thread.currentThread().id + "." + System.nanoTime())
        try {
            FileOutputStream(temporary).use { output ->
                output.write(format(registry).toByteArray())
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    f.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (ignored: Exception) {
                Files.move(temporary.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }

    companion object {
        const val FILE_NAME = "accounts"
        private const val VERSION = "1"

        /** Account slots on a device at most (`AccountSlot.MAX_ACCOUNTS`). */
        private const val MAX_SLOTS = 4

        internal fun format(registry: AccountRegistry) =
            "$VERSION\nactive=${registry.active}\nslots=${registry.slots.joinToString(",")}\n"

        /** Null for anything that is not a registry in this format. */
        internal fun parse(text: String): AccountRegistry? {
            val lines = text.lines()
            if (lines.firstOrNull() != VERSION) return null
            val values = lines.drop(1).mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 } }
            val fields = values.associate { (key, value) -> key to value }
            // Salvage the slots that are valid (0 until MAX_ACCOUNTS, as AccountSlot
            // requires): an out-of-range slot used to crash the first account() call, and
            // dropping the whole registry deleted the other accounts (audit core 7).
            val slots =
                fields["slots"]
                    ?.split(',')
                    ?.mapNotNull { it.trim().toIntOrNull() }
                    ?.filter { it in 0 until MAX_SLOTS }
                    ?.distinct()
                    .orEmpty()
            if (slots.isEmpty()) return null
            val active = fields["active"]?.toIntOrNull()?.takeIf { it in slots } ?: slots.first()
            return AccountRegistry(slots, active)
        }
    }
}
