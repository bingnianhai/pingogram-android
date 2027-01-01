package dev.kyralabs.pingogram.core.domain.focus

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.FocusUntil
import dev.kyralabs.pingogram.core.domain.model.ManualFocus
import dev.kyralabs.pingogram.core.domain.repository.FocusRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** What [FocusToggle.toggle] did. */
sealed interface FocusToggleResult {
    /** Focus is on with the profile [profileId] now, or off (null). */
    data class Done(
        val profileId: Long?,
    ) : FocusToggleResult

    /** There is no profile to turn on: the user makes one first. */
    data object NoProfiles : FocusToggleResult

    data class Failed(
        val error: DomainError,
    ) : FocusToggleResult
}

/**
 * Turns Focus on or off in one tap, as the Quick Settings tile does (board 31, owner decision 2026-11-15): off while a
 * profile is on, else the profile used last (the first profile before any was) on. Either holds until the schedule's
 * next change, or until turned off where no profile has a schedule, as the switcher's "Keep it on" starts.
 */
class FocusToggle(
    private val repository: FocusRepository,
    private val clock: WallClock,
) {
    suspend fun toggle(): FocusToggleResult {
        // One snapshot of all three (audit 2026-12-29 core low 5): reading them one by
        // one could mix profiles of before a change with the manual state of after it.
        val (profiles, manual, lastUsed) =
            combine(repository.profiles, repository.manual, repository.lastUsedId) { p, m, l ->
                Triple(p, m, l)
            }.first()
        if (profiles.isEmpty()) return FocusToggleResult.NoProfiles
        val now = clock.now()
        val zone = clock.zone()
        val active = FocusClock.active(profiles, manual, now, zone)
        val profileId =
            if (active != null) {
                null
            } else {
                (profiles.firstOrNull { it.id == lastUsed } ?: profiles.first()).id
            }
        val until =
            if (FocusClock.nextChange(profiles, now.epochSecond, zone) != null) {
                FocusUntil.ScheduleChange
            } else {
                FocusUntil.TurnedOff
            }
        return when (val saved = repository.setManual(ManualFocus(profileId, now.epochSecond, until))) {
            is Outcome.Success -> FocusToggleResult.Done(profileId)
            is Outcome.Failure -> FocusToggleResult.Failed(saved.error)
        }
    }
}
