package com.yvgui.mediafilter.domain.search

data class SystemAlbum(
    val key: String,
    val name: String,
    val filter: SearchFilter,
)

object SystemAlbums {

    val PRIMARY: List<SystemAlbum> = listOf(
        SystemAlbum("screenshots", "截屏", SearchFilter(screenshotsOnly = true)),
        SystemAlbum("food", "食物", SearchFilter(tags = setOf("food"))),
        SystemAlbum("pets", "宠物", SearchFilter(tags = setOf("cat", "dog"))),
        SystemAlbum("people", "人物", SearchFilter(tags = setOf("person"))),
    )

    /** Always-visible media type albums, shown below the recommendations. */
    val DEFAULTS: List<SystemAlbum> = listOf(
        SystemAlbum("images", "图片", SearchFilter(type = TypeFilter.IMAGE)),
        SystemAlbum("videos", "视频", SearchFilter(type = TypeFilter.VIDEO)),
    )

    val MORE: List<SystemAlbum> = listOf(
        SystemAlbum("screen", "屏幕", SearchFilter(tags = setOf("screen"))),
        SystemAlbum("computer", "电脑", SearchFilter(tags = setOf("computer"))),
        SystemAlbum("phone", "手机", SearchFilter(tags = setOf("phone"))),
        SystemAlbum("car", "车辆", SearchFilter(tags = setOf("car"))),
        SystemAlbum("recordings", "录屏", SearchFilter(screenRecordingsOnly = true)),
    )

    val ALL: List<SystemAlbum> = PRIMARY + DEFAULTS + MORE
}
