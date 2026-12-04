package com.yvgui.mediafilter.domain.tag

data class BuiltInTag(
    val id: String,
    val groupKey: String,
    val labelZh: String,
    val labelEn: String,
)

/**
 * COCO -> app tag mapping shared by the local detector. Keep this in sync with
 * the desktop tagger and `spike/TagVocabulary.kt`.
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

    val BUILT_IN_TAGS: List<BuiltInTag> = listOf(
        BuiltInTag("person", "people", "人物", "Person"),
        BuiltInTag("screen", "object", "屏幕", "Screen"),
        BuiltInTag("computer", "object", "电脑", "Computer"),
        BuiltInTag("phone", "object", "手机", "Phone"),
        BuiltInTag("food", "object", "食物", "Food"),
        BuiltInTag("cat", "object", "猫", "Cat"),
        BuiltInTag("dog", "object", "狗", "Dog"),
        BuiltInTag("car", "object", "车", "Car"),
    )

    fun tagsFor(cocoNames: Iterable<String>): Set<String> =
        cocoNames.mapNotNull { COCO_TO_TAG_ID[it] }.toSet()
}
