package com.yvgui.mediafilter.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.yvgui.mediafilter.domain.model.MediaAsset
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ordering used by every media grid. */
enum class MediaSort(val label: String) {
    TAKEN("拍摄日期"),
    ADDED("添加时间"),
    MODIFIED("修改时间"),
    SIZE("大小"),
}

/** One grouped block inside a media grid, with the item index of its header. */
data class MediaSection(
    val key: String,
    val label: String,
    val count: Int,
    val assets: List<MediaAsset>,
    val date: LocalDate? = null,
)

/**
 * Sorts and groups assets for display. Date sorts group by the corresponding local
 * day; size sort stays flat because day headers would be meaningless there.
 */
fun buildMediaSections(
    assets: List<MediaAsset>,
    sort: MediaSort,
    today: LocalDate = LocalDate.now(),
): List<MediaSection> {
    if (assets.isEmpty()) return emptyList()
    if (sort == MediaSort.SIZE) {
        val sorted = assets.sortedWith(
            compareByDescending<MediaAsset> { it.sizeBytes }.thenBy { it.id },
        )
        return listOf(MediaSection(key = "size", label = "", count = sorted.size, assets = sorted))
    }

    val zone = ZoneId.systemDefault()
    val sorted = assets.sortedWith(
        compareByDescending<MediaAsset> { it.sortTimestampMs(sort) }
            .thenByDescending { it.dateTakenMs }
            .thenBy { it.id },
    )
    val groups = LinkedHashMap<LocalDate, MutableList<MediaAsset>>()
    sorted.forEach { asset ->
        val date = Instant.ofEpochMilli(asset.sortTimestampMs(sort)).atZone(zone).toLocalDate()
        groups.getOrPut(date) { mutableListOf() }.add(asset)
    }
    return groups.map { (date, items) ->
        MediaSection(
            key = "${sort.name}-${date.toEpochDay()}",
            label = sectionLabel(date, sort, today),
            count = items.size,
            assets = items,
            date = date,
        )
    }
}

private fun MediaAsset.sortTimestampMs(sort: MediaSort): Long = when (sort) {
    MediaSort.TAKEN -> dateTakenMs
    MediaSort.ADDED -> dateAddedMs.takeIf { it > 0 } ?: dateTakenMs
    MediaSort.MODIFIED -> dateModifiedMs.takeIf { it > 0 } ?: dateTakenMs
    MediaSort.SIZE -> sizeBytes
}

private fun sectionLabel(date: LocalDate, sort: MediaSort, today: LocalDate): String {
    val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
    val day = when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        else -> if (date.year == today.year) {
            "${date.monthValue} 月 ${date.dayOfMonth} 日"
        } else {
            "${date.year} 年 ${date.monthValue} 月 ${date.dayOfMonth} 日"
        }
    }
    val prefix = when (sort) {
        MediaSort.ADDED -> "添加"
        MediaSort.MODIFIED -> "修改"
        else -> ""
    }
    return if (prefix.isEmpty()) "$day · $weekday" else "$day$prefix · $weekday"
}

/**
 * Rebuilds sections off the main thread. Keeps the previous sections visible while a
 * new sort is being computed, so changing the dropdown does not flash a skeleton.
 */
@Composable
fun rememberMediaSections(assets: List<MediaAsset>?, sort: MediaSort): List<MediaSection>? {
    var sections by remember {
        mutableStateOf(
            if (assets != null && assets.isEmpty()) emptyList<MediaSection>() else null,
        )
    }
    LaunchedEffect(assets, sort) {
        val snapshot = assets
        if (snapshot == null) {
            sections = null
        } else {
            sections = withContext(Dispatchers.Default) {
                buildMediaSections(snapshot, sort)
            }
        }
    }
    return sections
}
