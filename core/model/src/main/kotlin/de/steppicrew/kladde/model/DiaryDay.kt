package de.steppicrew.kladde.model

import java.time.Instant
import java.time.LocalDate

/**
 * The day page of [date]: "Wie war dein Tag?" in the user's words, and whether the user called
 * the day done ([completedAt]), which they may do with fields left empty.
 */
data class DiaryDay(
    val date: LocalDate,
    val text: String,
    val updatedAt: Instant,
    val completedAt: Instant? = null,
) {
    val isCompleted: Boolean get() = completedAt != null
}

/** How far a day page is filled in, for the strip of recent days. */
enum class DayState {
    EMPTY,
    STARTED,
    COMPLETED,
}
