package dev.kyralabs.pingogram.core.datastore

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stage 9.6: [LocalIdentityRepository] in the settings DataStore. Each account slot's overrides are a
 * string set under `local_identity.<slot>`, one encoded entry per user (see [encode]). A malformed
 * entry is dropped, never a crash. Local only: nothing here is sent anywhere.
 *
 * Robustness (audit 2026-12-31 R39): the overrides flow degrades to empty on any read failure — a
 * wrong-typed value from a poisoned restore throws [ClassCastException] inside the mapping, where an
 * upstream catch cannot see it, and this flow is collected in an application scope. Duplicate entries
 * for one user resolve deterministically on read and are cleaned up on the next save. The set is
 * capped, and an avatar picture's persistable URI grant is released once no override (in any slot)
 * and no wallpaper references it any more, instead of leaking a grant per picked picture.
 */
@Singleton
class DataStoreLocalIdentityRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
        @param:ApplicationContext private val context: Context,
    ) : LocalIdentityRepository {
        override fun overrides(accountSlot: Int): Flow<Map<Long, LocalIdentityOverride>> =
            dataStore.data
                .map { preferences ->
                    // Sorted before toMap: duplicate entries for one user
                    // resolve deterministically, not by set iteration order.
                    preferences[overridesKey(accountSlot)]
                        .orEmpty()
                        .sorted()
                        .mapNotNull(::decode)
                        .toMap()
                }
                .catch { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    emit(emptyMap())
                }
                .distinctUntilChanged()

        override suspend fun save(
            accountSlot: Int,
            userId: Long,
            override: LocalIdentityOverride,
        ): Outcome<Unit> {
            var orphanedUris = emptySet<String>()
            var overCap = false
            val outcome =
                edit { preferences ->
                    val beforeUris = preferences.avatarUris()
                    val key = overridesKey(accountSlot)
                    // Dedupe while here: one entry per user, the same
                    // deterministic winner the read path shows.
                    val kept =
                        deduped(preferences[key].orEmpty())
                            .filterNot { entry -> decode(entry)?.first == userId }
                    val clean = override.sanitised()
                    if (!clean.isEmpty && kept.size >= MAX_OVERRIDES) {
                        overCap = true
                        return@edit
                    }
                    preferences[key] =
                        if (clean.isEmpty) kept.toSet() else (kept + encode(userId, clean)).toSet()
                    orphanedUris = beforeUris - preferences.avatarUris()
                }
            if (overCap) {
                return Outcome.Failure(
                    DomainError.Unknown(code = 0, message = "Too many local identity overrides"),
                )
            }
            if (outcome is Outcome.Success) orphanedUris.forEach(::releaseGrantIfUnused)
            return outcome
        }

        override suspend fun clear(
            accountSlot: Int,
            userId: Long,
        ): Outcome<Unit> = save(accountSlot, userId, LocalIdentityOverride())

        /**
         * Releases [uri]'s persistable read grant, unless a wallpaper still uses the same picture.
         * The grant is per app, not per override, so the wallpaper preferences are checked too;
         * overrides in every slot were already accounted for by the caller.
         */
        private fun releaseGrantIfUnused(uri: String) {
            if (uri.isBlank()) return
            val wallpaperUses =
                context
                    .getSharedPreferences(WALLPAPER_PREFS, Context.MODE_PRIVATE)
                    .all
                    .values
                    .any { it == uri }
            if (wallpaperUses) return
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }

        private suspend fun edit(change: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(change)
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Local identity not saved: ${error.message}"))
            }
    }

/** Every avatar URI referenced by any slot's overrides in this preferences snapshot. */
private fun Preferences.avatarUris(): Set<String> =
    asMap()
        .filterKeys { it.name.startsWith("local_identity.") }
        .values
        .filterIsInstance<Set<*>>()
        .flatMap { entries -> entries.filterIsInstance<String>() }
        .mapNotNull { entry -> decode(entry)?.second?.avatarUri?.takeIf { it.isNotBlank() } }
        .toSet()

/** One entry per user: duplicates keep the sorted-last entry, the read path's winner. */
private fun deduped(entries: Set<String>): List<String> =
    entries
        .sorted()
        .mapNotNull { entry -> decode(entry)?.let { (userId, _) -> userId to entry } }
        .toMap()
        .values
        .toList()

private fun overridesKey(accountSlot: Int) = stringSetPreferencesKey("local_identity.$accountSlot")

// Overrides are per-person entertainment, not a database: the cap bounds
// the whole-set rewrite every save pays, far above any real use.
private const val MAX_OVERRIDES = 1_000

// GlassSettings' preferences file (core/ui), where the global and chat
// wallpaper URIs live; read here only to not release a shared grant.
private const val WALLPAPER_PREFS = "liquid_glass"

/**
 * Length caps and bidi/zero-width stripping: an override name is shown in
 * lists and notifications, where an unbounded or direction-spoofing string
 * can impersonate another chat.
 */
private fun LocalIdentityOverride.sanitised(): LocalIdentityOverride {
    fun clean(text: String, max: Int): String =
        text.filterNot { it in BIDI_CONTROLS }.trim().take(max)
    return copy(
        name = clean(name, 64),
        bio = clean(bio, 512),
        avatarUri = avatarUri.trim().take(2048),
    )
}

private val BIDI_CONTROLS =
    setOf('\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069', '\u200B', '\u200E', '\u200F', '\uFEFF')

/** One override as `userId|name|bio|avatarUri`, text escaped. */
private fun encode(
    userId: Long,
    override: LocalIdentityOverride,
): String =
    listOf(
        userId.toString(),
        URLEncoder.encode(override.name, Charsets.UTF_8.name()),
        URLEncoder.encode(override.bio, Charsets.UTF_8.name()),
        URLEncoder.encode(override.avatarUri, Charsets.UTF_8.name()),
    ).joinToString("|")

private fun decode(entry: String): Pair<Long, LocalIdentityOverride>? {
    // A stored entry is at most a capped name, bio and URI, escaped; a
    // longer one is not ours and is dropped rather than decoded whole.
    if (entry.length > MAX_ENTRY_LENGTH) return null
    val parts = entry.split("|")
    if (parts.size != 4) return null
    val userId = parts[0].toLongOrNull() ?: return null
    val name = runCatching { URLDecoder.decode(parts[1], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val bio = runCatching { URLDecoder.decode(parts[2], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    val avatarUri = runCatching { URLDecoder.decode(parts[3], Charsets.UTF_8.name()) }.getOrNull() ?: return null
    // Sanitise on the way out too: an entry written by another version or
    // a crafted restore gets the same caps as one saved through here.
    val override = LocalIdentityOverride(name = name, bio = bio, avatarUri = avatarUri).sanitised()
    return if (override.isEmpty) null else userId to override
}

private const val MAX_ENTRY_LENGTH = 8_192
