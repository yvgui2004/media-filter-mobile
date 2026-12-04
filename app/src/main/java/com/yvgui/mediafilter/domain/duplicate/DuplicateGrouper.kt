package com.yvgui.mediafilter.domain.duplicate

/**
 * Pure grouping logic for perceptual hashes. A group is built around its
 * highest-resolution image (the representative); an image joins only when it is
 * within [MAX_DISTANCE] bits of that representative and its aspect ratio is
 * close. This avoids union-find chaining, where A~B and B~C would pull in a
 * visually unrelated C.
 */
data class HashEntry(
    val assetId: Long,
    val hash: Long,
    val aspectMilli: Int,
    val pixelCount: Long,
)

data class DuplicateGroup(
    val representativeId: Long,
    val assetIds: List<Long>,
    val maxDistance: Int,
    val exact: Boolean,
)

object DuplicateGrouper {

    /** 8 of 64 bits => ~87.5% similarity; looser thresholds merge unrelated photos. */
    const val MAX_DISTANCE = 8
    const val MIN_GROUP_SIZE = 3
    const val ASPECT_TOLERANCE_PERMILLE = 30

    private const val BANDS = 8
    private const val BAND_BITS = 8

    fun group(entries: List<HashEntry>): List<DuplicateGroup> {
        if (entries.size < MIN_GROUP_SIZE) return emptyList()

        val buckets = HashMap<Int, MutableList<Int>>(entries.size * BANDS)
        entries.forEachIndexed { index, entry ->
            repeat(BANDS) { band ->
                val value = ((entry.hash ushr (band * BAND_BITS)) and 0xFFL).toInt()
                buckets.getOrPut((band shl BAND_BITS) or value) { ArrayList() }.add(index)
            }
        }

        val order = entries.indices.sortedWith(
            compareByDescending<Int> { entries[it].pixelCount }.thenBy { entries[it].assetId },
        )
        val assigned = BooleanArray(entries.size)
        val groups = ArrayList<DuplicateGroup>()

        for (repIndex in order) {
            if (assigned[repIndex]) continue
            val rep = entries[repIndex]
            assigned[repIndex] = true
            val members = mutableListOf(repIndex)
            var maxDistance = 0

            val candidates = HashSet<Int>()
            repeat(BANDS) { band ->
                val value = ((rep.hash ushr (band * BAND_BITS)) and 0xFFL).toInt()
                buckets[(band shl BAND_BITS) or value]?.let { candidates.addAll(it) }
            }

            for (candidateIndex in candidates) {
                if (assigned[candidateIndex]) continue
                val candidate = entries[candidateIndex]
                if (!aspectMatches(rep.aspectMilli, candidate.aspectMilli)) continue
                val distance = java.lang.Long.bitCount(rep.hash xor candidate.hash)
                if (distance > MAX_DISTANCE) continue
                assigned[candidateIndex] = true
                members += candidateIndex
                if (distance > maxDistance) maxDistance = distance
            }

            if (members.size >= MIN_GROUP_SIZE) {
                groups += DuplicateGroup(
                    representativeId = rep.assetId,
                    assetIds = members.map { entries[it].assetId },
                    maxDistance = maxDistance,
                    exact = maxDistance <= 2,
                )
            }
        }

        return groups.sortedWith(
            compareByDescending<DuplicateGroup> { it.assetIds.size }
                .thenBy { it.representativeId },
        )
    }

    private fun aspectMatches(a: Int, b: Int): Boolean {
        if (a <= 0 || b <= 0) return true
        val larger = maxOf(a, b)
        return kotlin.math.abs(a - b) * 1000 <= larger * ASPECT_TOLERANCE_PERMILLE
    }
}
