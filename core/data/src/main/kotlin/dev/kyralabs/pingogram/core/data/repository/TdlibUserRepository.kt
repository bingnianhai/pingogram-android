package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toUser
import dev.kyralabs.pingogram.core.data.mapper.toUserStatus
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityState
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.pick
import dev.kyralabs.pingogram.core.tdlib.AccountSlot
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import kotlin.reflect.KClass

/**
 * [UserRepository] on TDLib's users. TDLib announces each user with `updateUser` before any of its ids reaches the
 * app, and again whenever it changes, so every user is kept for the session: as many as the chats, members and
 * senders TDLib loaded. `updateUserStatus` changes the status of a known user; the `my_id` option names the
 * logged-in user.
 *
 * A user that changed only in fields Pingogram does not keep keeps its map, so [users] emits only real changes.
 */
@AccountScoped
class TdlibUserRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        slot: AccountSlot,
        localIdentity: LocalIdentityRepository,
        @ApplicationScope scope: CoroutineScope,
    ) : UserRepository,
        TdlibUpdateCache {
        private val store = UpdateStore(client, scope, USER_UPDATES, UserCache(), UserCache::reduce)

        // Stage 9.6: this account's local identity overrides, applied to every user this repository
        // hands out (never to the current user), and mirrored into LocalIdentityState for avatars.
        private val overrides: StateFlow<Map<Long, LocalIdentityOverride>> =
            localIdentity.overrides(slot.index.coerceAtLeast(0))
                .stateIn(scope, SharingStarted.Eagerly, initialValue = emptyMap())

        override val myUserId: StateFlow<Long?> =
            store.state.map { it.myUserId }.stateIn(scope, SharingStarted.Eagerly, initialValue = null)

        /**
         * Shown (override-applied) users by id, memoized on the exact user instance and
         * override (audit 2026-12-31 R35): with any override present, every emission used
         * to copy the overridden users into a brand-new map, so reference de-duplication
         * never hit and every consumer woke on every status change. Now an unchanged user
         * keeps its shown instance, and the flows de-duplicate entry by entry.
         */
        private val shownUsers = HashMap<Long, Pair<Pair<User, LocalIdentityOverride>, User>>()

        private fun shown(user: User, override: LocalIdentityOverride?, myUserId: Long?): User {
            if (override == null || override.isEmpty || myUserId == null || user.id == myUserId) return user
            synchronized(shownUsers) {
                val cached = shownUsers[user.id]
                if (cached != null && cached.first.first === user && cached.first.second == override) {
                    return cached.second
                }
                val shown = user.withLocalIdentity(override, myUserId)
                if (shownUsers.size >= MAX_SHOWN_USERS) shownUsers.clear()
                shownUsers[user.id] = (user to override) to shown
                return shown
            }
        }

        private fun PersistentMap<Long, User>.shownWith(
            local: Map<Long, LocalIdentityOverride>,
            myUserId: Long?,
        ): ImmutableMap<Long, User> {
            if (local.isEmpty() || myUserId == null) return this
            var result: PersistentMap<Long, User> = this
            for ((userId, override) in local) {
                val user = this[userId] ?: continue
                val shown = shown(user, override, myUserId)
                if (shown !== user) result = result.putting(userId, shown)
            }
            return result
        }

        // Entry-identical maps are the same users; the my_id option keeps the map.
        override val users: Flow<ImmutableMap<Long, User>> =
            combine(store.state, overrides) { cache, local ->
                LocalIdentityState.update(local)
                cache.users.shownWith(local, cache.myUserId)
            }.distinctUntilChanged { old, new -> old.sameEntriesAs(new) }

        // A status change keeps the profiles' map.
        override val profiles: Flow<ImmutableMap<Long, User>> =
            combine(store.state, overrides) { cache, local ->
                cache.profiles.shownWith(local, cache.myUserId)
            }.distinctUntilChanged { old, new -> old.sameEntriesAs(new) }

        override fun users(ids: Set<Long>): Flow<ImmutableMap<Long, User>> =
            users.map { all -> all.pick(ids) }.distinctUntilChanged()

        override fun user(id: Long): Flow<User?> =
            combine(store.state, overrides) { cache, local ->
                cache.users[id]?.let { shown(it, local[id], cache.myUserId) }
            }.distinctUntilChanged()

        override fun knownUser(id: Long): User? =
            store.state.value.let { cache ->
                cache.users[id]?.let { shown(it, overrides.value[id], cache.myUserId) }
            }

        override suspend fun getUser(id: Long): Outcome<User> {
            val cached = knownUser(id)
            if (cached != null) return Outcome.Success(cached)
            // The answer is not stored: TDLib sends updateUser before it, and a later update may overtake it here.
            return client.request(TdApi.GetUser(id)).map { answer ->
                shown(answer.toUser(), overrides.value[id], store.state.value.myUserId)
            }
        }
    }

private data class UserCache(
    val users: PersistentMap<Long, User> = persistentMapOf(),
    val myUserId: Long? = null,
    /** [users] as of each one's last profile change: a status change does not touch it ([UserRepository.profiles]). */
    val profiles: PersistentMap<Long, User> = persistentMapOf(),
) {
    fun reduce(update: TdApi.Update): UserCache =
        when (update) {
            is TdApi.UpdateUser -> {
                withUser(update.user.toUser())
            }

            is TdApi.UpdateUserStatus -> {
                val user = users[update.userId] ?: return this
                val changed = user.copy(status = update.status.toUserStatus())
                if (changed == user) this else copy(users = users.putting(user.id, changed))
            }

            is TdApi.UpdateOption -> {
                if (update.name != MY_ID_OPTION) return this
                // OptionValueEmpty once the option is gone.
                copy(myUserId = (update.value as? TdApi.OptionValueInteger)?.value)
            }

            else -> {
                this
            }
        }

    private fun withUser(user: User): UserCache =
        if (users[user.id] == user) {
            this
        } else {
            // The profile keeps its map while only the status differs from it.
            val profile = profiles[user.id]
            val sameProfile = profile != null && profile.copy(status = user.status) == user
            copy(
                users = users.putting(user.id, user),
                profiles = if (sameProfile) profiles else profiles.putting(user.id, user),
            )
        }
}

private const val MY_ID_OPTION = "my_id"

/** Cap on memoized shown (override-applied) users; cleared wholesale past it. */
private const val MAX_SHOWN_USERS = 512

/**
 * Whether two user maps hold the very same entries (same keys, identical [User] instances):
 * the de-duplication the users/profiles flows use, so an emission that only rebuilt the map
 * around unchanged users does not wake every consumer (audit 2026-12-31 R35).
 */
private fun ImmutableMap<Long, User>.sameEntriesAs(other: ImmutableMap<Long, User>): Boolean {
    if (this === other) return true
    if (size != other.size) return false
    for ((id, user) in this) {
        if (other[id] !== user) return false
    }
    return true
}

/** The updates its store's reducer handles. */
private val USER_UPDATES: Set<KClass<out TdApi.Update>> =
    setOf(
        TdApi.UpdateOption::class,
        TdApi.UpdateUser::class,
        TdApi.UpdateUserStatus::class,
    )

/** This map with the local identity overrides applied; the same instance where nothing applies. */
private fun PersistentMap<Long, User>.withLocalIdentity(
    local: Map<Long, LocalIdentityOverride>,
    myUserId: Long?,
): ImmutableMap<Long, User> {
    if (local.isEmpty()) return this
    var result: PersistentMap<Long, User> = this
    for ((userId, override) in local) {
        val user = this[userId] ?: continue
        val shown = user.withLocalIdentity(override, myUserId)
        if (shown !== user) result = result.putting(userId, shown)
    }
    return result
}

/** [this] as this device shows it under [override]; itself for the current user or no override. */
private fun User.withLocalIdentity(
    override: LocalIdentityOverride?,
    myUserId: Long?,
): User {
    // Audit 2026-12-31 R38: while my_id is unknown the current user cannot be told apart,
    // so no override applies yet — the user's own name/avatar must never flash a fake one.
    if (override == null || override.isEmpty || myUserId == null || id == myUserId) return this
    val name = override.name.trim()
    return copy(
        firstName = name.ifBlank { firstName },
        lastName = if (name.isBlank()) lastName else "",
        localIdentityName = name.takeIf { it.isNotBlank() },
        localBio = override.bio.trim().takeIf { it.isNotBlank() },
        localAvatarUri = override.avatarUri.trim().takeIf { it.isNotBlank() },
    )
}
