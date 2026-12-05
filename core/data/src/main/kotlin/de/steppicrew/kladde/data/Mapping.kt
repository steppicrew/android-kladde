package de.steppicrew.kladde.data

import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DiaryDay
import de.steppicrew.kladde.model.ExternalSource
import de.steppicrew.kladde.model.ImportedFrom
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.SubTypeLabel
import de.steppicrew.kladde.model.SubTypeLabelStatus
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerSource
import de.steppicrew.kladde.model.TrackerType
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun TrackerEntity.toModel() =
    Tracker(
        id = id,
        name = name,
        type = TrackerType.valueOf(type),
        unit = unit,
        createdAt = Instant.ofEpochMilli(createdAt),
        subTypes = if (subTypes.isEmpty()) emptyList() else subTypes.split(SUB_TYPE_SEPARATOR),
        scaleMin = scaleMin,
        scaleMax = scaleMax,
        source = if (sourcePackage != null && sourceStream != null) TrackerSource(sourcePackage, sourceStream) else null,
        onDayPage = onDayPage,
        role = role?.let { name -> TrackerRole.entries.firstOrNull { it.name == name } },
        ratingStyle = RatingStyle.entries.firstOrNull { it.name == ratingStyle } ?: RatingStyle.WEATHER,
        dayOrder = dayOrder,
    )

internal fun Tracker.toEntity() =
    TrackerEntity(
        id = id,
        name = name,
        type = type.name,
        unit = unit,
        createdAt = createdAt.toEpochMilli(),
        subTypes = subTypes.joinToString(SUB_TYPE_SEPARATOR),
        scaleMin = scaleMin,
        scaleMax = scaleMax,
        sourcePackage = source?.packageName,
        sourceStream = source?.stream,
        onDayPage = onDayPage,
        role = role?.name,
        ratingStyle = ratingStyle.name.takeIf { ratingStyle != RatingStyle.WEATHER },
        dayOrder = dayOrder,
    )

internal fun DataPointEntity.toModel() =
    DataPoint(
        id = id,
        trackerId = trackerId,
        at = Instant.ofEpochMilli(at),
        zone = ZoneId.of(zone),
        value = value,
        high = high,
        end = end?.let(Instant::ofEpochMilli),
        unit = unit,
        subType = subType,
        note = note,
        // The source columns are written together, so one of them decides.
        source =
            sourceId?.let {
                ExternalSource(checkNotNull(sourcePackage), checkNotNull(sourceStream), it, checkNotNull(sourceRev), sourceRaw)
            },
        day = day?.let(LocalDate::parse),
        imported = importSystem?.let { ImportedFrom(it, importApp, importValue) },
    )

internal fun DataPoint.toEntity(deleted: Boolean = false) =
    DataPointEntity(
        id = id,
        trackerId = trackerId,
        at = at.toEpochMilli(),
        zone = zone.id,
        value = value,
        high = high,
        end = end?.toEpochMilli(),
        unit = unit,
        subType = subType,
        note = note,
        sourcePackage = source?.packageName,
        sourceStream = source?.stream,
        sourceId = source?.externalId,
        sourceRev = source?.rev,
        sourceRaw = source?.raw,
        deleted = deleted,
        day = day?.toString(),
        importSystem = imported?.system,
        importApp = imported?.app,
        importValue = imported?.value,
    )

internal fun DiaryDayEntity.toModel() =
    DiaryDay(LocalDate.parse(date), text, Instant.ofEpochMilli(updatedAt), completedAt?.let(Instant::ofEpochMilli))

internal fun DiaryDay.toEntity() = DiaryDayEntity(date.toString(), text, updatedAt.toEpochMilli(), completedAt?.toEpochMilli())

internal fun SubTypeLabelEntity.toModel(): SubTypeLabel =
    SubTypeLabel(
        id = id,
        trackerId = trackerId,
        key = key,
        status = SubTypeLabelStatus.valueOf(status),
        createdAt = Instant.ofEpochMilli(createdAt),
        displayName = displayName,
        defaults = numbers(defaults),
        attrKeys = if (attrKeys.isEmpty()) emptyList() else attrKeys.split(SUB_TYPE_SEPARATOR),
        sourcePackage = sourcePackage,
        sourceStream = sourceStream,
        senderLabel = senderLabel,
        senderDefaults = numbers(senderDefaults),
    )

private fun numbers(json: String): Map<String, Double> {
    val obj = JSONObject(json)
    return obj.keys().asSequence().associateWith { obj.getDouble(it) }
}

internal fun SubTypeLabel.toEntity() =
    SubTypeLabelEntity(
        id = id,
        trackerId = trackerId,
        key = key,
        status = status.name,
        createdAt = createdAt.toEpochMilli(),
        displayName = displayName,
        defaults = JSONObject(defaults).toString(),
        attrKeys = attrKeys.joinToString(SUB_TYPE_SEPARATOR),
        sourcePackage = sourcePackage,
        sourceStream = sourceStream,
        senderLabel = senderLabel,
        senderDefaults = JSONObject(senderDefaults).toString(),
    )
