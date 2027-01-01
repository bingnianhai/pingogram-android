package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.PhoneNumberVisibilityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PhoneNumberVisibilityRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]). A file that
 * cannot be read and a missing key read as shown.
 */
@Singleton
class DataStorePhoneNumberVisibilityRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : PhoneNumberVisibilityRepository {
        override val hidden: Flow<Boolean> =
            dataStore.data
                .mapPreferences { it[HIDE_PHONE_NUMBERS] ?: false }
                .distinctUntilChanged()

        override suspend fun setHidden(hidden: Boolean): Outcome<Unit> =
            try {
                dataStore.edit { it[HIDE_PHONE_NUMBERS] = hidden }
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The key in the settings file; renaming it loses what users saved under it.
private val HIDE_PHONE_NUMBERS = booleanPreferencesKey("privacy.hide_phone_numbers")
