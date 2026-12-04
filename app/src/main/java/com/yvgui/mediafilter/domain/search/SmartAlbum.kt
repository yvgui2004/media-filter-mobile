package com.yvgui.mediafilter.domain.search

data class SmartAlbum(
    val id: Long,
    val name: String,
    val filter: SearchFilter,
    val pinned: Boolean,
    val createdAtMs: Long,
)
