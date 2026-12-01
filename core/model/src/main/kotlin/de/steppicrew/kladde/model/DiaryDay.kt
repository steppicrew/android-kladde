package de.steppicrew.kladde.model

import java.time.Instant
import java.time.LocalDate

/** The day page's text for [date]: "Wie war dein Tag?" in the user's words. */
data class DiaryDay(
    val date: LocalDate,
    val text: String,
    val updatedAt: Instant,
)
