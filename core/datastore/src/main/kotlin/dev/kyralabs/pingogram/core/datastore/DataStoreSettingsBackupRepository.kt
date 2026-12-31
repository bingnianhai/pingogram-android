package dev.kyralabs.pingogram.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.SettingsBackupRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [SettingsBackupRepository] on the app's settings file ([SettingsDataStore]): the keys of [BackedUpSettings] go into
 * backups, those of [LeftOutSettings] never do, and a test fails while a key of the file is in neither.
 */
@Singleton
class DataStoreSettingsBackupRepository
    @Inject
    constructor(
        @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
    ) : SettingsBackupRepository {
        override suspend fun backedUpSettings(): Map<String, Any> =
            try {
                dataStore.data
                    .first()
                    .asMap()
                    // Only values of the key's own type leave the phone: a
                    // wrong-typed value already in the file (an old restore,
                    // a version skew) must not poison the next backup too.
                    .filter { (key, value) -> settingTypeOf(key.name)?.accepts(value) == true }
                    .mapKeys { (key, _) -> key.name }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                emptyMap()
            }

        override suspend fun restoreSettings(settings: Map<String, Any>): Outcome<Unit> =
            try {
                // Validate before touching the file (audit 2026-12-29: a
                // backup whose values have the wrong type used to be
                // written verbatim, and every reader of that key then
                // crashed on ClassCastException, restore after restore).
                // An entry of the wrong type, or an implausibly large one,
                // is dropped and the setting already on the phone is kept;
                // a backed-up setting the backup simply lacks still goes
                // back to its default, as the interface promises.
                val valid =
                    settings.filter { (name, value) -> settingTypeOf(name)?.accepts(value) == true }
                val rejected = settings.keys.filter { isBackedUp(it) && it !in valid }.toSet()
                dataStore.edit { preferences ->
                    preferences
                        .asMap()
                        .keys
                        .filter { isBackedUp(it.name) && it.name !in rejected }
                        .forEach { preferences.remove(it) }
                    valid.forEach { (name, value) -> preferences.put(name, value) }
                }
                Outcome.Success(Unit)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Outcome.Failure(DomainError.Unknown(code = 0, message = "Settings not restored: ${error.message}"))
            }
    }

/** The type a backed-up setting is stored as; a backup value of any other type is not restored. */
internal enum class SettingType {
    Boolean,
    Int,
    Long,
    Float,
    String,
    StringSet,
    ;

    /** Whether [value] may be stored under a key of this type, size caps included. */
    fun accepts(value: Any): Boolean =
        when (this) {
            Boolean -> value is Boolean
            Int -> value is Int
            Long -> value is Long
            Float -> value is Float && value.isFinite()
            String -> value is String && value.length <= MAX_SETTING_STRING
            StringSet ->
                value is Set<*> && value.size <= MAX_SETTING_SET &&
                    value.all { it is String && it.length <= MAX_SETTING_ENTRY }
        }
}

// A setting is a choice, a word list or a favourites set, never a document:
// these caps only stop a crafted backup bloating the settings file.
private const val MAX_SETTING_STRING = 262_144
private const val MAX_SETTING_SET = 5_000
private const val MAX_SETTING_ENTRY = 8_192

/** Whether the setting [name] goes into backups. */
internal fun isBackedUp(name: String): Boolean = settingTypeOf(name) != null

/** The [SettingType] of the backed-up setting [name], or null when it never goes into backups. */
internal fun settingTypeOf(name: String): SettingType? =
    BackedUpSettings[name]
        ?: BackedUpSettings.entries.firstOrNull { (pattern, _) -> pattern.covers(name) }?.value

/**
 * Whether this name of [BackedUpSettings] or [LeftOutSettings] is [name]; ending with a dot it stands for every
 * key that starts with it, and a `*` segment (`auto_download.*.files`) stands for the one segment in between.
 */
internal fun String.covers(name: String): Boolean =
    when {
        endsWith(".") -> name.startsWith(this)
        contains(".*.") -> {
            val prefix = substringBefore(".*.") + "."
            val suffix = "." + substringAfter(".*.")
            name.startsWith(prefix) && name.endsWith(suffix) &&
                name.length > prefix.length + suffix.length &&
                '.' !in name.substring(prefix.length, name.length - suffix.length)
        }
        else -> name == this
    }

private fun MutablePreferences.put(
    name: String,
    value: Any,
) {
    when (value) {
        is Boolean -> this[booleanPreferencesKey(name)] = value
        is Int -> this[intPreferencesKey(name)] = value
        is Long -> this[longPreferencesKey(name)] = value
        is Float -> this[floatPreferencesKey(name)] = value
        is String -> this[stringPreferencesKey(name)] = value
        is Set<*> -> this[stringSetPreferencesKey(name)] = value.filterIsInstance<String>().toSet()
    }
}

/**
 * The settings file's keys that go into backups, each with the type it is stored as (see [String.covers] for the
 * pattern forms). A new setting stays out of backups until it is added here, with its type, or to [LeftOutSettings].
 */
internal val BackedUpSettings: Map<String, SettingType> =
    mapOf(
        "appearance.theme_mode" to SettingType.String,
        "appearance.dynamic_color" to SettingType.Boolean,
        "appearance.color_source" to SettingType.String,
        "appearance.chat_wallpaper_seeds." to SettingType.Int,
        "appearance.palette" to SettingType.String,
        "appearance.contrast" to SettingType.String,
        "appearance.amoled" to SettingType.Boolean,
        "appearance.chat.text_scale" to SettingType.Float,
        "appearance.chat.bubble_corners" to SettingType.String,
        "appearance.chat.wallpaper" to SettingType.String,
        "appearance.chat.group_bubbles" to SettingType.String,
        "appearance.chat.wallpaper_dimming" to SettingType.Int,
        "appearance.chat.header_style" to SettingType.String,
        "appearance.chat.shouts" to SettingType.Boolean,
        "appearance.chat.wallpaper_seed." to SettingType.Int,
        "auto_download.*.files" to SettingType.Boolean,
        "auto_download.*.photos" to SettingType.Boolean,
        "auto_download.*.videos" to SettingType.Boolean,
        "auto_download.*.voice_video_messages" to SettingType.Boolean,
        "auto_download.*.file_size_limit" to SettingType.Long,
        "auto_download.*.video_size_limit" to SettingType.Long,
        "bots.mini_apps" to SettingType.Boolean,
        "calls.data_saving" to SettingType.String,
        "chat.listen" to SettingType.Boolean,
        "chat.double_tap.incoming" to SettingType.Boolean,
        "chat.double_tap.outgoing" to SettingType.Boolean,
        "chat.double_tap.incoming_action" to SettingType.String,
        "chat.double_tap.outgoing_action" to SettingType.String,
        "chat_list.archive_row" to SettingType.String,
        "chat_list.show_stories" to SettingType.Boolean,
        "chat_list.swipe_start" to SettingType.String,
        "chat_list.swipe_end" to SettingType.String,
        "chat_list.swipe_changes_folder" to SettingType.Boolean,
        "chat_list.edit_folders_button" to SettingType.Boolean,
        "chat_list.chat_type_icons" to SettingType.Boolean,
        "chat_list.folder_tab_style" to SettingType.String,
        "chat_list.catch_up_includes_muted" to SettingType.Boolean,
        "chat_list.folder_tab_counters" to SettingType.Boolean,
        "chat_list.folder_tab_counters_include_muted" to SettingType.Boolean,
        "chat_list.folder_tabs_at_bottom" to SettingType.Boolean,
        "chat_list.drafts_button" to SettingType.Boolean,
        "chat_list.catch_up" to SettingType.Boolean,
        "chat_list.compact" to SettingType.Boolean,
        "chats.notes_and_names" to SettingType.Boolean,
        "cleanup.enabled" to SettingType.Boolean,
        "cleanup.months" to SettingType.Int,
        "composer.enter_sends_hardware" to SettingType.Boolean,
        "composer.enter_sends_on_screen" to SettingType.Boolean,
        "composer.send_with_ctrl_enter" to SettingType.Boolean,
        "composer.send_photos_original" to SettingType.Boolean,
        "composer.records_video_messages" to SettingType.Boolean,
        "composer.send_silently" to SettingType.Boolean,
        "composer.confirm_bot_commands" to SettingType.Boolean,
        "composer.undo_redo" to SettingType.Boolean,
        "composer.recent_emoji" to SettingType.String,
        "contacts.share_phone_number" to SettingType.Boolean,
        "daily_digest.enabled" to SettingType.Boolean,
        "daily_digest.minute" to SettingType.Int,
        "contacts.birthdays_row" to SettingType.Boolean,
        "focus.profiles" to SettingType.String,
        "focus.manual" to SettingType.String,
        "focus.last_used" to SettingType.Long,
        "focus.next_id" to SettingType.Long,
        "focus.shows_in_chat_list" to SettingType.Boolean,
        "keyword_alerts.words" to SettingType.String,
        "keyword_alerts.where" to SettingType.String,
        "keyword_alerts.folders" to SettingType.String,
        "keyword_alerts.alert_when_muted" to SettingType.Boolean,
        "keyword_alerts.show_in_chat_list" to SettingType.Boolean,
        "language.app_language" to SettingType.String,
        "muted_words.enabled" to SettingType.Boolean,
        "muted_words.words" to SettingType.String,
        "notifications.from_all_accounts" to SettingType.Boolean,
        "notifications.device_messages_enabled" to SettingType.Boolean,
        "notifications.device_channels_enabled" to SettingType.Boolean,
        "notifications.keep_connected" to SettingType.Boolean,
        "notifications.unified_push" to SettingType.Boolean,
        "playback.raise_to_listen" to SettingType.Boolean,
        "playback.pause_when_lowered" to SettingType.Boolean,
        "playback.skip_silence" to SettingType.Boolean,
        "playback.speed" to SettingType.Float,
        "power_saving.mode" to SettingType.String,
        "power_saving.kept_on" to SettingType.StringSet,
        "privacy.hide_phone_numbers" to SettingType.Boolean,
        "privacy.secret_chat_link_previews" to SettingType.Boolean,
        "privacy.direct_share" to SettingType.Boolean,
        "privacy.show_ids" to SettingType.Boolean,
        "privacy.incognito_keyboard" to SettingType.Boolean,
        "privacy.send_typing_status" to SettingType.Boolean,
        "privacy.clean_links" to SettingType.Boolean,
        "privacy.screen" to SettingType.Boolean,
        "proxy.auto_switch" to SettingType.Boolean,
        "share.chats_shown_first" to SettingType.String,
        "stickers.suggestions" to SettingType.String,
        "stickers.loop" to SettingType.Boolean,
        "stickers.opens_emoji_packs" to SettingType.Boolean,
        "transcription.automatic" to SettingType.Boolean,
        "unanswered.button" to SettingType.Boolean,
        "unanswered.after_days" to SettingType.Int,
        "media.douyin_style" to SettingType.Boolean,
        "media.video_feed_mode" to SettingType.String,
        "media.video_feed_random" to SettingType.Boolean,
        "music.play_mode" to SettingType.String,
        "music.favourites." to SettingType.StringSet,
    )

/**
 * The settings file's keys that never go into backups, and why; one ending with a dot stands for every key that starts
 * with it. (The account registry and the widgets' state are files of their own, never in the settings file.)
 */
internal val LeftOutSettings: Map<String, String> =
    mapOf(
        "passcode." to "the passcode stays as it is on the phone a backup is restored on",
        "backup." to "the backup folder's grant and the restore card's choices are this phone's",
        "downloads_folder." to "the Downloads folder's grant is this phone's",
        "privacy.locked_chats" to "a locked chat's existence is itself private",
        "media_viewer.controls_hint_shown" to "a one-time hint",
        "transcription.notice_shown" to "a one-time hint",
        "notifications.prompt_dismissed" to "a one-time prompt",
        "notifications.push_distributor" to "names a push distributor app on this phone",
        "notifications.push_registration." to "this phone's registrations with its push distributor app",
        "notifications.permission_requested" to "a one-time prompt, about this phone's permission",
        "contacts.sync_prompt_dismissed" to "a one-time prompt",
        "ai_editor.acknowledged" to "consent given on this phone",
        "contacts.sync_enabled" to "syncs this phone's contacts, with its permission",
        "contacts.sync_last_synced" to "about this phone's contacts",
        "welcome.pack_collapsed." to "a one-time hint per chat",
        "birthday.declined." to "a one-time prompt per chat",
        "pinned.hidden_up_to." to "a pinned message hidden in one chat until the next one",
        "translation.bar_hidden." to "a translate bar hidden in one chat",
        // Whether local identity overrides belong in a backup is the
        // owner's call (audit 2026-12-31, consultation 6): the avatar URI
        // is this phone's grant and dies on another phone, so until that
        // is decided they stay on this phone, registered here rather
        // than silently missing from the allowlist.
        "local_identity." to "local identity overrides stay on this phone until the owner decides otherwise",
    )
