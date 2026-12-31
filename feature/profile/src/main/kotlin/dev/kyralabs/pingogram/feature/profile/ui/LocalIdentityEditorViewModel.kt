package dev.kyralabs.pingogram.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityRepository
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Stage 9.6: the local identity editor's state — the override kept for the user being edited under
 * the account slot the editor was opened in, and saving or restoring it. Local only; nothing
 * reaches the server.
 *
 * The loaded override is tagged with its user (and slot): until the tag matches the user the host
 * asked to edit, there is nothing to show or save, so a slow first read can never present an empty
 * override — or the previous person's — as this one's (audit R37).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LocalIdentityEditorViewModel
    @Inject
    constructor(
        private val localIdentity: LocalIdentityRepository,
        private val graphs: AccountGraphs,
    ) : ViewModel() {
        /** Who is being edited, in which account slot; captured at [open], never re-read later. */
        private val editing = MutableStateFlow<Pair<Int, Long>?>(null)

        /** The override of the user [open]ed, tagged with slot and user; null while it loads. */
        val override: StateFlow<LoadedOverride?> =
            editing
                .flatMapLatest { target ->
                    if (target == null) {
                        flowOf(null)
                    } else {
                        localIdentity.overrides(target.first).combine(editing) { all, current ->
                            // Only the still-current target's override is ever handed out.
                            if (current == target) {
                                LoadedOverride(
                                    target.first,
                                    target.second,
                                    all[target.second] ?: LocalIdentityOverride(),
                                )
                            } else {
                                null
                            }
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        private val mutableSaveFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** A save the store refused, for the host to say so; the optimistic value is rolled back. */
        val saveFailed: SharedFlow<Unit> = mutableSaveFailed.asSharedFlow()

        fun open(userId: Long) {
            editing.value = graphs.activeSlot.value to userId
        }

        fun save(override: LocalIdentityOverride) {
            val (slot, id) = editing.value ?: return
            // Show it at once, but only in the slot it belongs to; a refused write rolls it back
            // below instead of leaving the screen claiming a save that never landed (audit R34).
            val previous = LocalIdentityState.overrides.value[id]
            if (graphs.activeSlot.value == slot) applyLocally(id, override)
            viewModelScope.launch {
                when (localIdentity.save(slot, id, override)) {
                    is Outcome.Success -> {
                        // The users flow mirrors the store into LocalIdentityState and may have
                        // overwritten the optimistic value with the pre-save one while writing.
                        if (graphs.activeSlot.value == slot) applyLocally(id, override)
                    }

                    is Outcome.Failure -> {
                        val shown = LocalIdentityState.overrides.value[id]
                        if (graphs.activeSlot.value == slot && shown == override.takeUnless { it.isEmpty }) {
                            applyLocally(id, previous ?: LocalIdentityOverride())
                        }
                        mutableSaveFailed.tryEmit(Unit)
                    }
                }
            }
        }

        fun restore() = save(LocalIdentityOverride())

        private fun applyLocally(
            id: Long,
            override: LocalIdentityOverride,
        ) {
            LocalIdentityState.update(
                if (override.isEmpty) {
                    LocalIdentityState.overrides.value - id
                } else {
                    LocalIdentityState.overrides.value + (id to override)
                },
            )
        }
    }

/** A loaded local identity [override], known to belong to [userId] under account [slot]. */
data class LoadedOverride(
    val slot: Int,
    val userId: Long,
    val override: LocalIdentityOverride,
)
