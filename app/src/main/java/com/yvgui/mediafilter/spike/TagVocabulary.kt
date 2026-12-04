package com.yvgui.mediafilter.spike

/**
 * The local detector's COCO classes mapped onto the app's built-in tag ids.
 *
 * Kept identical to the desktop tagger's COCO_TO_TAG_ID so the two models are
 * compared on the same vocabulary. Scene / shot-size / technical tags are
 * cloud-only and have no COCO equivalent.
 */
object TagVocabulary {

    val COCO_TO_TAG_ID: Map<String, String> = mapOf(
        "person" to "person",
        "tv" to "screen",
        "laptop" to "computer",
        "cell phone" to "phone",
        "cat" to "cat",
        "dog" to "dog",
        "car" to "car",
        "bus" to "car",
        "truck" to "car",
        "bicycle" to "car",
        "motorcycle" to "car",
        "pizza" to "food",
        "banana" to "food",
        "sandwich" to "food",
        "orange" to "food",
        "broccoli" to "food",
        "carrot" to "food",
        "hot dog" to "food",
        "donut" to "food",
        "cake" to "food",
        "bowl" to "food",
    )

    val LOCAL_TAG_IDS: Set<String> = COCO_TO_TAG_ID.values.toSet()

    fun tagsFor(cocoNames: Iterable<String>): Set<String> =
        cocoNames.mapNotNull { COCO_TO_TAG_ID[it] }.toSet()
}
