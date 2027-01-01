package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.DeviceNotificationPreferences
import dev.kyralabs.pingogram.core.domain.repository.DeviceNotificationPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [DeviceNotificationPreferencesRepository] in the app's settings, a Preferences DataStore ([SettingsDataStore]).
 * Missing keys read as the defaults ([DeviceNotificationPreferences]): message notifications on, channels' off.
 * A file that cannot be read, or a value of the wrong type, reads as all off: corruption must not resurrect
 * notifications the user may have turned off.
 */
@Singleton
class DataStoreDeviceNotificationPreferencesRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : DeviceNotificationPreferencesRepository {
        override val preferences: Flow<DeviceNotificationPreferences> =
            dataStore.data
                .map { stored ->
                    val defaults = DeviceNotificationPreferences()
                    DeviceNotificationPreferences(
                        messageNotificationsEnabled =
                            stored[MESSAGE_NOTIFICATIONS] ?: defaults.messageNotificationsEnabled,
                        channelNotificationsEnabled =
                            stored[CHANNEL_NOTIFICATIONS] ?: defaults.channelNotificationsEnabled,
                    )
                }
                // Corrupt/unreadable reads as all-off (fail closed), unlike
                // missing keys, which take the defaults. The catch sits
                // after the map: a wrong-typed value throws inside it.
                .catch { error ->
                    if (error is IOException || error is ClassCastException) {
                        emit(
                            DeviceNotificationPreferences(
                                messageNotificationsEnabled = false,
                                channelNotificationsEnabled = false,
                            ),
                        )
                    } else {
                        throw error
                    }
                }
                .distinctUntilChanged()

        override suspend fun setMessageNotificationsEnabled(enabled: Boolean): Outcome<Unit> =
            save { it[MESSAGE_NOTIFICATIONS] = enabled }

        override suspend fun setChannelNotificationsEnabled(enabled: Boolean): Outcome<Unit> =
            save { it[CHANNEL_NOTIFICATIONS] = enabled }

        private suspend fun save(edit: (MutablePreferences) -> Unit): Outcome<Unit> =
            try {
                dataStore.edit(edit)
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not saved: ${error.message}"))
            }
    }

// The keys in the settings file; renaming them loses what users saved under them.
private val MESSAGE_NOTIFICATIONS = booleanPreferencesKey("notifications.device_messages_enabled")
private val CHANNEL_NOTIFICATIONS = booleanPreferencesKey("notifications.device_channels_enabled")
