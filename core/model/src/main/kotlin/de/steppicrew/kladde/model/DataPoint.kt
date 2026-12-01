package de.steppicrew.kladde.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Where a data point came from when another app logged it. */
data class ExternalSource(
    /** The sending app's package; identity was checked by its signing certificate. */
    val packageName: String,
    val stream: String,
    /** The sender's own id for the event; unique per (packageName, stream). */
    val externalId: String,
    /** The sender's revision; a stored point only ever moves to a higher one. */
    val rev: Long,
    /** The entry as the sender sent it (ADX JSON), so attrs and fields we don't map aren't lost. */
    val raw: String? = null,
)

/**
 * Where a value was taken over from on the device, such as Health Connect: the [system], the app
 * that recorded it there ([app]), and the value as taken over, so a change by hand shows.
 */
data class ImportedFrom(
    val system: String,
    val app: String?,
    val value: Double?,
) {
    companion object {
        const val HEALTH_CONNECT = "health_connect"
    }
}

/**
 * One measurement or event of a tracker. Stored as a UTC instant plus the zone it was
 * recorded in, because the user's local day matters. [unit] travels with the value.
 */
data class DataPoint(
    val id: String,
    val trackerId: String,
    val at: Instant,
    val zone: ZoneId,
    val value: Double? = null,
    /** Upper bound of a range value; [value] is the lower bound. */
    val high: Double? = null,
    /** End of a duration or time range. */
    val end: Instant? = null,
    val unit: String? = null,
    val subType: String? = null,
    /** The text of a [TrackerType.SHORT_TEXT] value, or a note on any other. */
    val note: String? = null,
    val source: ExternalSource? = null,
    /** For a value of a whole day (the day page): that day, which [at] (when it was set) may not be. */
    val day: LocalDate? = null,
    /** Taken over from another store on the device; null when entered by hand or sent by an app. */
    val imported: ImportedFrom? = null,
) {
    /** Taken over, then changed by hand. */
    val isEdited: Boolean get() = imported != null && imported.value != value
}
