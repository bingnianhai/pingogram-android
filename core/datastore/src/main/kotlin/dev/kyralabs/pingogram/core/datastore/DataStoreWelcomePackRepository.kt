package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.WelcomePackRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [WelcomePackRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]): one key per chat whose
 * welcome pack was collapsed. A file that cannot be read reads as nothing collapsed, so the worst case is a pack that
 * shows again.
 */
@Singleton
class DataStoreWelcomePackRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : WelcomePackRepository {
        override fun isCollapsed(chatId: Long): Flow<Boolean> =
            dataStore.data
                .mapPreferences { it[keyOf(chatId)] == true }
                .distinctUntilChanged()

        override suspend fun collapse(chatId: Long): Outcome<Unit> =
            try {
                dataStore.edit { it[keyOf(chatId)] = true }
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The key of the settings file; renaming it shows collapsed packs again.
private fun keyOf(chatId: Long) = booleanPreferencesKey("welcome.pack_collapsed.$chatId")
