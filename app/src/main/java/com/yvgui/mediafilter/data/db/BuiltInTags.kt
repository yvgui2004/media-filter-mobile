package com.yvgui.mediafilter.data.db

import com.yvgui.mediafilter.domain.tag.TagVocabulary

object BuiltInTags {
    const val KIND_BUILT_IN = 1

    val ALL: List<TagEntity> = TagVocabulary.BUILT_IN_TAGS.map { tag ->
        TagEntity(
            id = tag.id,
            groupKey = tag.groupKey,
            kind = KIND_BUILT_IN,
            labelZh = tag.labelZh,
            labelEn = tag.labelEn,
        )
    }
}
