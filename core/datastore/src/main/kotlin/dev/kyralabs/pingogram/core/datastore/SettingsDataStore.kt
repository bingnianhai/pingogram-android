package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Qualifier

/** Qualifies the `DataStore<Preferences>` of the app's settings file, which the settings repositories share. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class SettingsDataStore

/**
 * Maps the settings file to a repository's settings, degrading to the defaults — [transform] of no settings at
 * all — when the file cannot be read, and when a stored value has the wrong type for its key.
 *
 * The wrong-type case is the one a plain `catch` upstream of `map` never sees: the [ClassCastException] is
 * thrown inside the mapping, downstream of the catch, so it used to reach the collector and could crash the
 * process (audit 2026-12-31 R39, the same family as the backup-poisoning entry of 2026-12-29). A value of the
 * wrong type can still be in the file from a restore made before backups were type-checked, or a version skew;
 * it now reads as the default instead of taking the app down, and the next save of that setting overwrites it.
 * Any other failure of [transform] is a bug and still propagates.
 */
internal fun <T> Flow<Preferences>.mapPreferences(transform: (Preferences) -> T): Flow<T> =
    map { preferences ->
        try {
            transform(preferences)
        } catch (_: ClassCastException) {
            transform(emptyPreferences())
        }
    }.catch { error ->
        if (error is IOException) emit(transform(emptyPreferences())) else throw error
    }
