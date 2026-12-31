package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.HiddenTranslateBarsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [HiddenTranslateBarsRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]): one key per
 * chat whose translate bar was closed. A file that cannot be read reads as nothing closed, so the worst case is a bar
 * that shows again.
 */
@Singleton
class DataStoreHiddenTranslateBarsRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : HiddenTranslateBarsRepository {
        override fun isHidden(chatId: Long): Flow<Boolean> =
            dataStore.data
                .mapPreferences { it[keyOf(chatId)] == true }
                .distinctUntilChanged()

        override suspend fun hide(chatId: Long): Outcome<Unit> =
            try {
                dataStore.edit { it[keyOf(chatId)] = true }
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The key of the settings file; renaming it shows closed bars again.
private fun keyOf(chatId: Long) = booleanPreferencesKey("translation.bar_hidden.$chatId")
