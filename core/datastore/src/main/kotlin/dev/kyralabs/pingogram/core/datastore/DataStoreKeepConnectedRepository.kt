package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.KeepConnectedRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [KeepConnectedRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). On by default
 * (stage 7.4): a missing key — a fresh install, or a restored backup that never saved the choice — reads as on, so
 * messages keep arriving after the task is swiped away without the user first finding the switch. Only an
 * explicitly saved `false` turns it off, and that survives updates and backup restores (the key is in the settings
 * backup's allowlist), so nobody who turned it off is opted back in. A file that cannot be read, or a value of
 * the wrong type, reads as off instead: corruption must not resurrect a keep-alive the user may have turned off.
 */
@Singleton
class DataStoreKeepConnectedRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : KeepConnectedRepository {
        override val keepConnected: Flow<Boolean> =
            dataStore.data
                .map { it[KEEP_CONNECTED] ?: true }
                // Corrupt/unreadable reads as off (fail closed), unlike a
                // missing key, which is the stage 7.4 default-on. The
                // catch sits after the map: a wrong-typed value throws
                // ClassCastException inside the mapping, downstream of
                // where an upstream catch could see it.
                .catch { error ->
                    if (error is IOException || error is ClassCastException) emit(false) else throw error
                }
                .distinctUntilChanged()

        override suspend fun setKeepConnected(enabled: Boolean): Outcome<Unit> =
            try {
                dataStore.edit { it[KEEP_CONNECTED] = enabled }
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The key in the settings file; renaming it loses what users saved under it.
private val KEEP_CONNECTED = booleanPreferencesKey("notifications.keep_connected")
