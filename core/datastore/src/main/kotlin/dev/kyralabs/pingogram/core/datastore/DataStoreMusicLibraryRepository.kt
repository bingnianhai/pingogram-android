package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.MusicFavourite
import dev.kyralabs.pingogram.core.domain.repository.MusicLibraryRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 8.9: [MusicLibraryRepository] in the settings DataStore. The mode is its enum name; each account slot's
 * favourites are a string set under `music.favourites.<slot>`, one encoded song per entry (see [encode]), the
 * hearting time first so the set still sorts newest first. A malformed entry is dropped, never a crash.
 * The set is capped (audit 2026-12-29: unbounded, rewritten whole on every toggle): hearting past the
 * cap drops the oldest favourites, and duplicate entries for one song are cleaned up on read and write.
 */
@Singleton
class DataStoreMusicLibraryRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : MusicLibraryRepository {
        override val playMode: Flow<MusicPlayMode> =
            dataStore.data
                .mapPreferences { preferences ->
                    MusicPlayMode.entries.firstOrNull { it.name == preferences[PLAY_MODE] }
                        ?: MusicPlayMode.ListLoop
                }.distinctUntilChanged()

        override suspend fun setPlayMode(mode: MusicPlayMode): Outcome<Unit> =
            edit { it[PLAY_MODE] = mode.name }

        override fun favourites(accountSlot: Int): Flow<List<MusicFavourite>> =
            dataStore.data
                .mapPreferences { preferences ->
                    preferences[favouritesKey(accountSlot)]
                        .orEmpty()
                        .mapNotNull(::decode)
                        .sortedByDescending { it.first }
                        .distinctBy { (_, favourite) -> favourite.chatId to favourite.messageId }
                        .map { it.second }
                }.distinctUntilChanged()

        override suspend fun toggleFavourite(
            accountSlot: Int,
            favourite: MusicFavourite,
        ): Outcome<Unit> =
            edit { preferences ->
                val key = favouritesKey(accountSlot)
                val current = deduped(preferences[key].orEmpty())
                val existing =
                    current.firstOrNull { entry ->
                        decode(entry)?.second?.let {
                            it.chatId == favourite.chatId && it.messageId == favourite.messageId
                        } == true
                    }
                preferences[key] =
                    if (existing != null) {
                        (current - existing).toSet()
                    } else {
                        // Newest first, capped: the oldest fall off.
                        (listOf(encode(System.currentTimeMillis(), favourite)) + current)
                            .take(MAX_FAVOURITES)
                            .toSet()
                    }
            }

        override suspend fun removeFavourite(
            accountSlot: Int,
            chatId: Long,
            messageId: Long,
        ): Outcome<Unit> =
            edit { preferences ->
                val key = favouritesKey(accountSlot)
                preferences[key] =
                    deduped(preferences[key].orEmpty()).filterNot { entry ->
                        decode(entry)?.second?.let { it.chatId == chatId && it.messageId == messageId } == true
                    }.toSet()
            }

        private suspend fun edit(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Music library not saved: ${error.message}"))
            }
    }

private val PLAY_MODE = stringPreferencesKey("music.play_mode")

// A thousand hearted songs per account is far past real use; the cap
// bounds the whole-set rewrite every toggle pays.
private const val MAX_FAVOURITES = 1_000

/** Entries newest first, one per song: duplicates keep the newest hearting. */
private fun deduped(entries: Set<String>): List<String> =
    entries
        .mapNotNull { entry -> decode(entry)?.let { (heartedAt, favourite) -> Triple(heartedAt, favourite, entry) } }
        .sortedByDescending { it.first }
        .distinctBy { (_, favourite, _) -> favourite.chatId to favourite.messageId }
        .map { it.third }

private fun favouritesKey(accountSlot: Int) = stringSetPreferencesKey("music.favourites.$accountSlot")

/** One favourite as `heartedAt|chatId|messageId|fileId|durationSeconds|coverFileId|title|performer`, text escaped. */
private fun encode(
    heartedAt: Long,
    favourite: MusicFavourite,
): String =
    listOf(
        heartedAt.toString(),
        favourite.chatId.toString(),
        favourite.messageId.toString(),
        favourite.fileId.toString(),
        favourite.durationSeconds.toString(),
        (favourite.coverFileId ?: 0).toString(),
        URLEncoder.encode(favourite.title.take(MAX_TEXT), Charsets.UTF_8.name()),
        URLEncoder.encode(favourite.performer.take(MAX_TEXT), Charsets.UTF_8.name()),
    ).joinToString("|")

private const val MAX_TEXT = 512

private fun decode(entry: String): Pair<Long, MusicFavourite>? {
    if (entry.length > MAX_ENTRY_LENGTH) return null
    val parts = entry.split("|")
    if (parts.size != 8) return null
    val heartedAt = parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
    val chatId = parts[1].toLongOrNull() ?: return null
    val messageId = parts[2].toLongOrNull() ?: return null
    val fileId = parts[3].toIntOrNull() ?: return null
    val duration = parts[4].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val cover = parts[5].toIntOrNull()?.takeIf { it != 0 }
    val title = runCatching { URLDecoder.decode(parts[6], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val performer = runCatching { URLDecoder.decode(parts[7], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    return heartedAt to MusicFavourite(chatId, messageId, fileId, title.take(MAX_TEXT), performer.take(MAX_TEXT), duration, cover)
}

private const val MAX_ENTRY_LENGTH = 8_192
