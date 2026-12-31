package dev.kyralabs.pingogram.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.IO
import dev.kyralabs.pingogram.core.datastore.DataStoreAccountNotificationsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreAppearanceRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreAutoDownloadRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreBackupSettingsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreCallSettingsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreChatWallpaperSeedsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreContactSyncSettingsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreDeviceNotificationPreferencesRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreKeepConnectedRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreLocalIdentityRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreKeywordAlertsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreMusicLibraryRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreMutedWordsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreNotificationPromptRepository
import dev.kyralabs.pingogram.core.datastore.DataStorePasscodeRepository
import dev.kyralabs.pingogram.core.datastore.DataStorePlaybackSettingsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreSettingsBackupRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreTranscriptionSettingsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreUnifiedPushRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreViewerHintsRepository
import dev.kyralabs.pingogram.core.datastore.DataStoreWallpaperSeedRepository
import dev.kyralabs.pingogram.core.datastore.SettingsDataStore
import dev.kyralabs.pingogram.core.domain.repository.AccountNotificationsRepository
import dev.kyralabs.pingogram.core.domain.repository.AppearanceRepository
import dev.kyralabs.pingogram.core.domain.repository.AutoDownloadRepository
import dev.kyralabs.pingogram.core.domain.repository.BackupSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.CallSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatWallpaperSeedsRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactSyncSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceNotificationPreferencesRepository
import dev.kyralabs.pingogram.core.domain.repository.KeepConnectedRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import dev.kyralabs.pingogram.core.domain.repository.KeywordAlertsRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicLibraryRepository
import dev.kyralabs.pingogram.core.domain.repository.MutedWordsRepository
import dev.kyralabs.pingogram.core.domain.repository.NotificationPromptRepository
import dev.kyralabs.pingogram.core.domain.repository.PasscodeRepository
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.SettingsBackupRepository
import dev.kyralabs.pingogram.core.domain.repository.TranscriptionSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.UnifiedPushRepository
import dev.kyralabs.pingogram.core.domain.repository.ViewerHintsRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperSeedRepository
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob

/**
 * The app's settings file, a Preferences DataStore in `filesDir/datastore/settings.preferences_pb` (never backed up:
 * the app allows no backup), and the repositories on it. One instance per process: DataStore refuses two for one
 * file. It reads and writes on the IO dispatcher, in a scope that lives as long as the process.
 */
@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // One binding per settings repository, as RepositoryModule has one per repository.
interface DataStoreModule {
    @Binds
    fun appearanceRepository(repository: DataStoreAppearanceRepository): AppearanceRepository

    @Binds
    fun wallpaperSeedRepository(repository: DataStoreWallpaperSeedRepository): WallpaperSeedRepository

    @Binds
    fun chatWallpaperSeedsRepository(repository: DataStoreChatWallpaperSeedsRepository): ChatWallpaperSeedsRepository

    @Binds
    fun notificationPromptRepository(repository: DataStoreNotificationPromptRepository): NotificationPromptRepository

    @Binds
    fun viewerHintsRepository(repository: DataStoreViewerHintsRepository): ViewerHintsRepository

    @Binds
    fun keepConnectedRepository(repository: DataStoreKeepConnectedRepository): KeepConnectedRepository

    @Binds
    fun unifiedPushRepository(repository: DataStoreUnifiedPushRepository): UnifiedPushRepository

    @Binds
    fun accountNotificationsRepository(
        repository: DataStoreAccountNotificationsRepository,
    ): AccountNotificationsRepository

    @Binds
    fun deviceNotificationPreferencesRepository(
        repository: DataStoreDeviceNotificationPreferencesRepository,
    ): DeviceNotificationPreferencesRepository

    @Binds
    fun playbackSettingsRepository(repository: DataStorePlaybackSettingsRepository): PlaybackSettingsRepository

    @Binds
    fun musicLibraryRepository(repository: DataStoreMusicLibraryRepository): MusicLibraryRepository

    @Binds
    fun localIdentityRepository(repository: DataStoreLocalIdentityRepository): LocalIdentityRepository

    @Binds
    fun settingsBackupRepository(repository: DataStoreSettingsBackupRepository): SettingsBackupRepository

    @Binds
    fun backupSettingsRepository(repository: DataStoreBackupSettingsRepository): BackupSettingsRepository

    @Binds
    fun keywordAlertsRepository(repository: DataStoreKeywordAlertsRepository): KeywordAlertsRepository

    @Binds
    fun mutedWordsRepository(repository: DataStoreMutedWordsRepository): MutedWordsRepository

    @Binds
    fun transcriptionSettingsRepository(
        repository: DataStoreTranscriptionSettingsRepository,
    ): TranscriptionSettingsRepository

    @Binds
    fun callSettingsRepository(repository: DataStoreCallSettingsRepository): CallSettingsRepository

    @Binds
    fun passcodeRepository(repository: DataStorePasscodeRepository): PasscodeRepository

    @Binds
    fun autoDownloadRepository(repository: DataStoreAutoDownloadRepository): AutoDownloadRepository

    @Binds
    fun contactSyncSettingsRepository(
        repository: DataStoreContactSyncSettingsRepository,
    ): ContactSyncSettingsRepository

    companion object {
        @Provides
        @Singleton
        @SettingsDataStore
        fun settingsDataStore(
            @ApplicationContext context: Context,
            @Dispatcher(IO) ioDispatcher: CoroutineDispatcher,
        ): DataStore<Preferences> {
            val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
            val store =
                PreferenceDataStoreFactory.create(
                    // A corrupt file starts over with the defaults rather than failing every read.
                    // The corrupt bytes are kept aside first (the newest two): starting over used
                    // to erase every setting, the app lock included, with nothing left to recover
                    // from or diagnose (audit 2026-12-29). Whether corruption should instead fail
                    // closed behind the lock is the owner's call; this only stops the data loss
                    // being silent and irreversible.
                    corruptionHandler =
                        ReplaceFileCorruptionHandler {
                            archiveCorruptSettings(context)
                            emptyPreferences()
                        },
                    scope = scope,
                    produceFile = { context.preferencesDataStoreFile(SETTINGS_FILE) },
                )
            // Stage 9.8 removed local message-text editing at the owner's
            // request; the rewritten texts it stored must not linger.
            scope.launch {
                runCatching {
                    store.edit { preferences ->
                        preferences.asMap().keys
                            .filter { it.name.startsWith("local_message_text.") }
                            .forEach { preferences.remove(it) }
                    }
                }
            }
            return store
        }

        private const val SETTINGS_FILE = "settings"
    }
}

/** Copies the corrupt settings file beside itself as `settings.corrupt-<millis>.preferences_pb`, keeping two. */
private fun archiveCorruptSettings(context: Context) {
    runCatching {
        val file = context.preferencesDataStoreFile("settings")
        if (!file.exists() || file.length() == 0L) return
        val archive =
            java.io.File(file.parentFile, "settings.corrupt-${System.currentTimeMillis()}.preferences_pb")
        file.copyTo(archive, overwrite = false)
        file.parentFile
            ?.listFiles { candidate -> candidate.name.startsWith("settings.corrupt-") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(2)
            ?.forEach { it.delete() }
    }
}
